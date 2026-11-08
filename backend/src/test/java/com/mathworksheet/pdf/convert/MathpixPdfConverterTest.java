package com.mathworksheet.pdf.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.ocr.MathpixCredentials;
import com.mathworksheet.ocr.OcrException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** 진짜 Mathpix 대신 테스트 안에서 띄운 가짜 서버를 부른다. 실제 키도 실제 호출도 없다 */
class MathpixPdfConverterTest {

    @TempDir
    Path dir;

    HttpServer server;
    final List<String> requests = new ArrayList<>();
    final AtomicInteger polls = new AtomicInteger();
    volatile String submitResponse = "{\"pdf_id\":\"abc\"}";
    volatile int submitStatus = 200;
    volatile int pollsUntilDone = 2;
    final List<String> appKeys = new ArrayList<>();
    String submittedBody;

    final MathpixCredentials key = new MathpixCredentials("test-id", "test-key-0000");
    Path pdf;

    /** 고른 쪽만 묶은 PDF를 보내므로 Mathpix는 1쪽부터 센다 */
    static final String LINES = "{\"pages\":[{\"page\":1,\"page_width\":2067,\"page_height\":2658,\"lines\":[{\"type\":\"text\",\"text\":\"01\"}]},"
            + "{\"page\":2,\"page_width\":2067,\"page_height\":2658,\"lines\":[]}]}";
    volatile int deleteFailures;

    @BeforeEach
    void setUp() throws IOException {
        // 8쪽짜리 진짜 PDF. 쪽마다 너비를 달리해(100+쪽) 어느 쪽이 묶였는지 알 수 있게 한다
        pdf = dir.resolve("교과서.pdf");
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
            for (int i = 1; i <= 8; i++) {
                doc.addPage(new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(100 + i, 200)));
            }
            doc.save(pdf.toFile());
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/pdf", this::handle);
        server.start();
    }

    void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        requests.add(ex.getRequestMethod() + " " + path);
        appKeys.add(ex.getRequestHeaders().getFirst("app_key"));
        String body;
        int status = 200;
        if (ex.getRequestMethod().equals("POST")) {
            submittedBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            body = submitResponse;
            status = submitStatus;
        } else if (ex.getRequestMethod().equals("DELETE")) {
            body = "{}";
            if (deleteFailures > 0) {
                deleteFailures--;
                status = 500;
            }
        } else if (path.endsWith(".lines.json")) {
            body = LINES;
        } else if (path.endsWith(".mmd")) {
            body = "\\section*{01}";
        } else {
            boolean done = polls.incrementAndGet() >= pollsUntilDone;
            body = done ? "{\"status\":\"completed\",\"num_pages\":2,\"percent_done\":100}" : "{\"status\":\"split\",\"percent_done\":50}";
        }
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    MathpixPdfConverter converter(Optional<MathpixCredentials> credentials) {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v3/pdf");
        return new MathpixPdfConverter(() -> credentials, HttpClient.newHttpClient(), base, Duration.ofMillis(1),
                Duration.ofSeconds(5), d -> { });
    }

    @Test
    void 지정한_쪽만_묶어_보내고_완료될_때까지_기다린_뒤_원래_쪽_번호로_원문을_받고_서버_결과를_지운다() {
        PdfConverter.Result r = converter(Optional.of(key)).convert(pdf, PageSet.parse("5-6"));

        // 파일 전체가 아니라 고른 2쪽만 묶은 PDF를 보내므로 쪽 범위는 1-2
        assertThat(submittedBody).contains("\"page_ranges\":\"1-2\"").contains("\"improve_mathpix\":false")
                .contains("filename=\"input.pdf\"");
        assertThat(r.pages()).containsOnlyKeys(5, 6);
        assertThat(r.pages().get(5)).contains("\"01\"").contains("\"page\":5");
        assertThat(r.pages().get(6)).contains("\"page\":6");
        assertThat(r.requested()).isEqualTo(2);
        assertThat(r.mmd()).isEqualTo("\\section*{01}");
        assertThat(polls.get()).isEqualTo(2);
        assertThat(requests.getLast()).isEqualTo("DELETE /v3/pdf/abc");
        assertThat(appKeys).containsOnly("test-key-0000");
    }

    @Test
    void 보낼_PDF에는_고른_쪽만_차례로_들어간다() throws IOException {
        byte[] subset = MathpixPdfConverter.subset(pdf, List.of(3, 7));

        try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(subset)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
            assertThat(doc.getPage(0).getMediaBox().getWidth()).isEqualTo(103f);
            assertThat(doc.getPage(1).getMediaBox().getWidth()).isEqualTo(107f);
        }
        assertThatThrownBy(() -> MathpixPdfConverter.subset(pdf, List.of(9))).hasMessageContaining("9쪽이 없습니다");
    }

    @Test
    void 서버_결과_지우기가_잠깐_실패하면_다시_한다() {
        deleteFailures = 2;

        converter(Optional.of(key)).convert(pdf, PageSet.parse("5-6"));

        assertThat(requests.stream().filter(r -> r.startsWith("DELETE"))).hasSize(3);
    }

    @Test
    void 키가_없으면_부르지_않는다() {
        assertThatThrownBy(() -> converter(Optional.empty()).convert(pdf, PageSet.parse("1")))
                .isInstanceOf(OcrException.class).satisfies(e -> assertThat(((OcrException) e).isKeyProblem()).isTrue());
        assertThat(requests).isEmpty();
    }

    @Test
    void HTTP_200_안의_error와_키_오류는_다시_시도하지_않는다() {
        submitResponse = "{\"error\":\"Invalid credentials\",\"error_info\":{\"id\":\"http_unauthorized\"}}";
        assertThatThrownBy(() -> converter(Optional.of(key)).convert(pdf, PageSet.parse("1")))
                .isInstanceOf(OcrException.class).hasMessageContaining("Invalid credentials");
        assertThat(requests).containsExactly("POST /v3/pdf");

        requests.clear();
        submitStatus = 401;
        assertThatThrownBy(() -> converter(Optional.of(key)).convert(pdf, PageSet.parse("1")))
                .satisfies(e -> assertThat(((OcrException) e).isKeyProblem()).isTrue());
        assertThat(requests).hasSize(1);
    }

    @Test
    void 서버_오류는_올리기를_3번까지_다시_시도한다() {
        submitStatus = 503;
        submitResponse = "{}";
        assertThatThrownBy(() -> converter(Optional.of(key)).convert(pdf, PageSet.parse("1")))
                .isInstanceOf(OcrException.class);
        assertThat(requests).containsExactly("POST /v3/pdf", "POST /v3/pdf", "POST /v3/pdf");
    }

    @Test
    void 정해진_시간_안에_끝나지_않으면_멈추고_서버_결과는_지운다() {
        pollsUntilDone = Integer.MAX_VALUE;
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v3/pdf");
        MathpixPdfConverter slow = new MathpixPdfConverter(() -> Optional.of(key), HttpClient.newHttpClient(), base,
                Duration.ofSeconds(1), Duration.ofSeconds(3), d -> { });
        assertThatThrownBy(() -> slow.convert(pdf, PageSet.parse("1"))).hasMessageContaining("끝나지 않았습니다");
        assertThat(requests.getLast()).isEqualTo("DELETE /v3/pdf/abc");
    }

    @Test
    void 쪽_목록을_Mathpix_형식으로_읽고_쓴다() {
        assertThat(PageSet.parse("5, 11,19-20")).containsExactly(5, 11, 19, 20);
        assertThat(PageSet.format(PageSet.parse("1,2,3,5,7-8"))).isEqualTo("1-3,5,7-8");
        assertThatThrownBy(() -> PageSet.parse("3-1")).isInstanceOf(IllegalArgumentException.class);
    }
}
