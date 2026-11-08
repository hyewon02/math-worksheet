package com.mathworksheet.pdf.convert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ocr.MathpixCredentials;
import com.mathworksheet.ocr.OcrException;

/**
 * Mathpix v3/pdf 호출(설계서 4장). 비동기다: 올리기 → 상태 확인(완료까지) → 줄 데이터·Markdown 받기 → 서버 결과 지우기.
 * <p>
 * 실험(E1)에서 확인한 것: {@code page_ranges}로 요청한 쪽만 처리하고(num_pages 일치), 쪽 이미지는 CropBox 기준 약 250dpi다.
 * 주의: Mathpix는 오류를 HTTP 200에 {@code error} 칸으로 돌려주기도 한다. 키는 예외 메시지·로그에 넣지 않는다.
 */
public class MathpixPdfConverter implements PdfConverter {

    private static final Logger log = LoggerFactory.getLogger(MathpixPdfConverter.class);

    public static final URI BASE = URI.create("https://api.mathpix.com/v3/pdf");

    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    /** 잠깐 뒤 다시 하면 될 수 있는 오류(Mathpix 문서 "Error Handling") */
    private static final Set<String> RETRYABLE_ERRORS = Set.of("sys_exception", "connection_closed");
    static final int MAX_SUBMIT_ATTEMPTS = 3;
    /** 상태 확인이 이만큼 연달아 실패하면 멈춘다 */
    static final int MAX_POLL_FAILURES = 5;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Supplier<Optional<MathpixCredentials>> credentials;
    private final HttpClient http;
    private final URI base;
    private final Duration pollInterval;
    private final Duration maxWait;
    private final Sleeper sleeper;

    public MathpixPdfConverter(Supplier<Optional<MathpixCredentials>> credentials, HttpClient http, URI base,
                               Duration pollInterval, Duration maxWait, Sleeper sleeper) {
        this.credentials = credentials;
        this.http = http;
        this.base = base;
        this.pollInterval = pollInterval;
        this.maxWait = maxWait;
        this.sleeper = sleeper;
    }

    /**
     * 요청 옵션. 수식 구분자는 원고 형식과 같게, improve_mathpix=false로 Mathpix가 보관·학습에 쓰지 않게 한다.
     */
    static Map<String, Object> options(SortedSet<Integer> pages) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("page_ranges", PageSet.format(pages));
        o.put("math_inline_delimiters", List.of("\\(", "\\)"));
        o.put("math_display_delimiters", List.of("\\[", "\\]"));
        o.put("rm_spaces", true);
        o.put("metadata", Map.of("improve_mathpix", false));
        return o;
    }

    @Override
    public Result convert(Path pdf, SortedSet<Integer> pages) {
        MathpixCredentials key = credentials.get().orElseThrow(() ->
                OcrException.keyProblem("Mathpix 키가 설정되지 않았습니다. 설정 화면에서 키를 입력해 주세요."));
        // 필요한 쪽만 새 PDF로 묶어 보낸다(설계서 10장, 6-1). 전에는 파일 전체를 올리고 쪽 범위만 지정했다
        List<Integer> order = new java.util.ArrayList<>(pages);
        byte[] subset = subset(pdf, order);
        SortedSet<Integer> sent = new java.util.TreeSet<>();
        for (int i = 1; i <= order.size(); i++) {
            sent.add(i);
        }
        String id = submitWithRetry(key, subset, sent);
        try {
            JsonNode status = waitUntilDone(key, id);
            String lines = get(key, id + ".lines.json");
            String mmd = get(key, id + ".mmd");
            Map<Integer, String> byPage = new LinkedHashMap<>();
            for (JsonNode page : read(lines, "줄 데이터").path("pages")) {
                int local = page.path("page").asInt();
                if (local < 1 || local > order.size()) {
                    throw new OcrException("Mathpix가 보내지 않은 쪽(" + local + ")을 돌려주었습니다.", false, null);
                }
                // 쪽 번호만 원래 파일 기준으로 바꾼다. 글자·좌표는 받은 그대로다(절대 원칙 1)
                int original = order.get(local - 1);
                ((com.fasterxml.jackson.databind.node.ObjectNode) page).put("page", original);
                byPage.put(original, page.toString());
            }
            return new Result(byPage, mmd, status.toString(), status.path("num_pages").asInt(byPage.size()));
        } finally {
            delete(key, id);
        }
    }

    /** 원래 PDF에서 고른 쪽만 차례로 담은 새 PDF(메모리에서만 만들고 디스크에 남기지 않는다) */
    static byte[] subset(Path pdf, List<Integer> pages) {
        try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(pdf.toFile());
             org.apache.pdfbox.pdmodel.PDDocument out = new org.apache.pdfbox.pdmodel.PDDocument()) {
            for (int p : pages) {
                if (p < 1 || p > doc.getNumberOfPages()) {
                    throw new OcrException("PDF에 " + p + "쪽이 없습니다(전체 " + doc.getNumberOfPages() + "쪽).", false, null);
                }
                out.importPage(doc.getPage(p - 1));
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            out.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new OcrException("PDF를 읽을 수 없습니다: " + pdf.getFileName(), false, e);
        }
    }

    private String submitWithRetry(MathpixCredentials key, byte[] pdf, SortedSet<Integer> pages) {
        OcrException last = null;
        for (int attempt = 1; attempt <= MAX_SUBMIT_ATTEMPTS; attempt++) {
            try {
                return submit(key, pdf, pages);
            } catch (OcrException e) {
                if (!e.isRetryable() || attempt == MAX_SUBMIT_ATTEMPTS) {
                    throw e;
                }
                last = e;
                pause(Duration.ofSeconds(2L * attempt));
            }
        }
        throw last;
    }

    String submit(MathpixCredentials key, byte[] pdf, SortedSet<Integer> pages) {
        String boundary = "----mathworksheet-" + UUID.randomUUID();
        byte[] body;
        try {
            body = multipart(boundary, pdf, pages);
        } catch (IOException e) {
            throw new OcrException("보낼 PDF를 만들 수 없습니다.", false, e);
        }
        HttpRequest request = HttpRequest.newBuilder(base)
                .timeout(Duration.ofMinutes(5))
                .header("app_id", key.appId())
                .header("app_key", key.appKey())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = send(request);
        JsonNode root = checked(response.statusCode(), response.body());
        String id = root.path("pdf_id").asText("");
        if (id.isEmpty()) {
            throw new OcrException("Mathpix가 변환 번호를 주지 않았습니다.", false, null);
        }
        return id;
    }

    JsonNode waitUntilDone(MathpixCredentials key, String id) {
        long waited = 0;
        int failures = 0;
        while (true) {
            try {
                JsonNode status = checked(200, get(key, id));
                String s = status.path("status").asText("");
                if ("completed".equals(s)) {
                    return status;
                }
                if ("error".equals(s)) {
                    throw new OcrException("Mathpix 변환 실패: " + status.path("error").asText(s), false, null);
                }
                failures = 0;
            } catch (OcrException e) {
                if (!e.isRetryable() || ++failures >= MAX_POLL_FAILURES) {
                    throw e;
                }
            }
            if (waited >= maxWait.toMillis()) {
                throw new OcrException("Mathpix 변환이 " + maxWait.toMinutes() + "분 안에 끝나지 않았습니다. 다시 시도해 주세요.",
                        true, null);
            }
            pause(pollInterval);
            waited += pollInterval.toMillis();
        }
    }

    private String get(MathpixCredentials key, String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/" + path))
                .timeout(Duration.ofMinutes(2))
                .header("app_id", key.appId())
                .header("app_key", key.appKey())
                .GET().build();
        HttpResponse<String> response = send(request);
        if (response.statusCode() != 200) {
            checked(response.statusCode(), response.body());
            throw new OcrException("Mathpix 응답 오류(HTTP " + response.statusCode() + ")", response.statusCode() >= 500, null);
        }
        return response.body();
    }

    static final int MAX_DELETE_ATTEMPTS = 3;

    /**
     * 결과를 받은 뒤 Mathpix 서버의 사본을 지운다(보관 최소화, 설계서 10장). 잠깐 실패하면 3번까지 다시 한다(6-1).
     * 끝내 실패해도 변환 결과는 쓰고, 기록만 남긴다
     */
    private void delete(MathpixCredentials key, String id) {
        for (int attempt = 1; attempt <= MAX_DELETE_ATTEMPTS; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/" + id))
                        .timeout(Duration.ofSeconds(30))
                        .header("app_id", key.appId())
                        .header("app_key", key.appKey())
                        .DELETE().build();
                int code = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                if (code == 200 || code == 404) {
                    return;
                }
                log.warn("Mathpix 서버 결과 삭제 실패(HTTP {}, {}번째): {}", code, attempt, id);
            } catch (IOException e) {
                log.warn("Mathpix 서버 결과 삭제 실패({}번째): {}", attempt, id);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (attempt < MAX_DELETE_ATTEMPTS) {
                try {
                    sleeper.sleep(Duration.ofSeconds(2L * attempt));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new OcrException("Mathpix에 연결할 수 없습니다. 인터넷 연결을 확인해 주세요.", true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OcrException("Mathpix 요청이 중단되었습니다.", true, e);
        }
    }

    /** HTTP 상태와 본문의 error 칸을 함께 본다 */
    static JsonNode checked(int status, String body) {
        if (status == 401 || status == 403) {
            throw OcrException.keyProblem("Mathpix 키가 맞지 않거나 사용이 중지되었습니다. 설정 화면에서 키를 확인해 주세요.");
        }
        if (status == 429) {
            throw new OcrException("Mathpix 사용 한도를 넘었습니다. 잠시 뒤 다시 시도하거나 콘솔에서 한도를 확인해 주세요.", true, null);
        }
        if (status >= 500) {
            throw new OcrException("Mathpix 서버 오류(" + status + ")입니다. 잠시 뒤 다시 시도합니다.", true, null);
        }
        JsonNode root = read(body, "응답");
        if (root.hasNonNull("error") && !"error".equals(root.path("status").asText())) {
            String id = root.path("error_info").path("id").asText("");
            throw new OcrException("Mathpix 오류: " + root.get("error").asText() + (id.isEmpty() ? "" : " (" + id + ")"),
                    RETRYABLE_ERRORS.contains(id), null);
        }
        if (status != 200) {
            throw new OcrException("Mathpix 응답 오류(HTTP " + status + ")", false, null);
        }
        return root;
    }

    private static JsonNode read(String body, String what) {
        try {
            return JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new OcrException("Mathpix " + what + "을 읽을 수 없습니다.", false, e);
        }
    }

    private void pause(Duration d) {
        try {
            sleeper.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OcrException("Mathpix 대기가 중단되었습니다.", true, e);
        }
    }

    private byte[] multipart(String boundary, byte[] pdf, SortedSet<Integer> pages) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // 파일 이름은 Mathpix가 쓰지 않는다. 한글 이름이 헤더를 깨지 않게 고정한다
        write(out, "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"input.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n");
        out.write(pdf);
        write(out, "\r\n--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"options_json\"\r\n\r\n"
                + JSON.writeValueAsString(options(pages))
                + "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.UTF_8));
    }
}
