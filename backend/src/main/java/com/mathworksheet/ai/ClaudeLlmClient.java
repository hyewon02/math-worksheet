package com.mathworksheet.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Claude Messages API 구현. 답은 JSON 스키마 응답 형식(output_config.format)으로 받는다.
 * 현재 모델(Opus 5.5·Sonnet 5.5·Haiku 5.5)은 도구 강제 호출(tool_choice)과 temperature를 받지 않고 생각을 끌 수 없어,
 * 생각 깊이는 output_config.effort로 정한다. API가 받지 않는 스키마 제약(minLength·minItems·maxItems)은 보낼 때만 빼고
 * 받은 뒤 {@link JsonSchemaCheck}가 원래 스키마로 다시 검사한다.
 * 일시 오류(429, 5xx, 529 과부하)는 기다렸다가 다시 한다. 키는 헤더에만 넣고 로그·예외에 남기지 않는다.
 */
public class ClaudeLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(ClaudeLlmClient.class);

    public static final URI BASE = URI.create("https://api.anthropic.com/v1/messages");
    static final String VERSION = "2023-06-01";
    static final int MAX_ATTEMPTS = 4;
    private static final Set<Integer> RETRYABLE = Set.of(429, 500, 502, 503, 504, 529);

    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Supplier<Optional<String>> key;
    private final HttpClient http;
    private final URI base;
    private final Sleeper sleeper;
    private final Duration timeout;

    public ClaudeLlmClient(Supplier<Optional<String>> key, HttpClient http, URI base, Duration timeout, Sleeper sleeper) {
        this.key = key;
        this.http = http;
        this.base = base;
        this.timeout = timeout;
        this.sleeper = sleeper;
    }

    public static ClaudeLlmClient create(LlmCredentialsProvider provider) {
        return new ClaudeLlmClient(provider::get, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build(), BASE,
                Duration.ofMinutes(5), d -> Thread.sleep(d.toMillis()));
    }

    static ObjectNode body(Request r) {
        ObjectNode b = JSON.createObjectNode();
        b.put("model", r.model());
        b.put("max_tokens", r.maxTokens());
        b.put("system", r.system());
        ObjectNode message = b.putArray("messages").addObject().put("role", "user");
        if (r.images().isEmpty()) {
            message.put("content", r.user());
        } else {
            // 그림을 먼저, 글을 뒤에(그림을 보고 답하는 지시가 글에 있다)
            com.fasterxml.jackson.databind.node.ArrayNode content = message.putArray("content");
            for (byte[] png : r.images()) {
                ObjectNode image = content.addObject().put("type", "image");
                image.putObject("source").put("type", "base64").put("media_type", "image/png")
                        .put("data", java.util.Base64.getEncoder().encodeToString(png));
            }
            content.addObject().put("type", "text").put("text", r.user());
        }
        ObjectNode config = b.putObject("output_config");
        config.put("effort", r.effort());
        config.putObject("format").put("type", "json_schema").set("schema", apiSchema(r.schema()));
        return b;
    }

    /** API가 받지 않는 제약을 뺀 사본(원래 스키마는 그대로 둔다) */
    static JsonNode apiSchema(JsonNode schema) {
        JsonNode copy = schema.deepCopy();
        strip(copy);
        return copy;
    }

    private static void strip(JsonNode n) {
        if (n instanceof ObjectNode o) {
            o.remove(java.util.List.of("minLength", "maxLength", "minItems", "maxItems", "minimum", "maximum"));
            o.properties().forEach(e -> strip(e.getValue()));
        } else if (n.isArray()) {
            n.forEach(ClaudeLlmClient::strip);
        }
    }

    @Override
    public boolean needsKey() {
        return true;
    }

    @Override
    public Response call(Request r) {
        String apiKey = key.get().orElseThrow(() -> new LlmException(
                "LLM 키가 없습니다. 설정 화면이나 application-local.yml(app.llm.api-key)에 넣어 주세요."));
        String payload;
        try {
            payload = JSON.writeValueAsString(body(r));
        } catch (IOException e) {
            throw new LlmException("요청을 만들 수 없습니다", e);
        }
        long start = System.currentTimeMillis();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> res;
            try {
                res = http.send(HttpRequest.newBuilder(base).timeout(timeout)
                        .header("x-api-key", apiKey)
                        .header("anthropic-version", VERSION)
                        .header("content-type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8)).build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (IOException e) {
                if (attempt < MAX_ATTEMPTS) {
                    backoff(attempt, "연결 오류");
                    continue;
                }
                throw new LlmException("LLM 서버에 연결할 수 없습니다", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmException("중단됨", e);
            }
            if (RETRYABLE.contains(res.statusCode()) && attempt < MAX_ATTEMPTS) {
                backoff(attempt, "HTTP " + res.statusCode());
                continue;
            }
            if (res.statusCode() != 200) {
                throw new LlmException("LLM 호출 실패(HTTP " + res.statusCode() + ", " + errorType(res.body()) + ")");
            }
            return parse(res.body(), r, System.currentTimeMillis() - start);
        }
    }

    static Response parse(String body, Request r, long millis) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (IOException e) {
            throw new LlmException("LLM 답을 읽을 수 없습니다", e);
        }
        String stop = root.path("stop_reason").asText();
        if ("max_tokens".equals(stop)) {
            throw new LlmException("LLM 답이 길이 제한에서 잘렸습니다(" + r.purpose().label + ")");
        }
        if ("refusal".equals(stop)) {
            throw new LlmException("LLM이 답하지 않았습니다(안전 판단, " + r.purpose().label + ")");
        }
        // 생각 블록은 건너뛰고 마지막 글 블록이 JSON 답이다
        String text = null;
        for (JsonNode c : root.path("content")) {
            if ("text".equals(c.path("type").asText())) {
                text = c.path("text").asText();
            }
        }
        if (text == null) {
            throw new LlmException("LLM이 정해진 형식으로 답하지 않았습니다(" + r.purpose().label + ")");
        }
        JsonNode output;
        try {
            output = JSON.readTree(text);
        } catch (IOException e) {
            throw new LlmException("LLM 답이 JSON이 아닙니다(" + r.purpose().label + ")", e);
        }
        JsonNode usage = root.path("usage");
        // 단가는 요청한 모델 이름으로 계산한다(답의 model에는 날짜가 붙을 수 있음)
        return new Response(output, r.model(), usage.path("input_tokens").asInt(),
                usage.path("output_tokens").asInt(), millis, false);
    }

    private static String errorType(String body) {
        try {
            JsonNode e = JSON.readTree(body).path("error");
            String msg = e.path("message").asText("");
            // API가 돌려준 오류 문구(키·요청 본문은 들어 있지 않다)
            return e.path("type").asText("알 수 없는 오류") + (msg.isEmpty() ? "" : ": " + (msg.length() > 200 ? msg.substring(0, 200) : msg));
        } catch (IOException e) {
            return "알 수 없는 오류";
        }
    }

    private void backoff(int attempt, String why) {
        Duration d = Duration.ofSeconds(2L << (attempt - 1));
        log.warn("LLM 일시 오류({}), {}초 뒤 다시 시도({}/{})", why, d.toSeconds(), attempt, MAX_ATTEMPTS - 1);
        try {
            sleeper.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("중단됨", e);
        }
    }
}
