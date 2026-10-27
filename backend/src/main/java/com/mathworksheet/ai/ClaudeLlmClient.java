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
 * Claude Messages API 구현. 구조화 출력은 도구 하나를 강제로 부르게 해서 받는다(tool_choice = 그 도구).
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
        b.put("temperature", r.temperature());
        b.put("system", r.system());
        b.putArray("messages").addObject().put("role", "user").put("content", r.user());
        ObjectNode tool = b.putArray("tools").addObject();
        tool.put("name", r.schemaName());
        tool.put("description", "답을 이 형식으로 돌려준다(" + r.purpose().label + ")");
        tool.set("input_schema", r.schema());
        b.putObject("tool_choice").put("type", "tool").put("name", r.schemaName());
        return b;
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
        if ("max_tokens".equals(root.path("stop_reason").asText())) {
            throw new LlmException("LLM 답이 길이 제한에서 잘렸습니다(" + r.purpose().label + ")");
        }
        JsonNode output = null;
        for (JsonNode c : root.path("content")) {
            if ("tool_use".equals(c.path("type").asText()) && r.schemaName().equals(c.path("name").asText())) {
                output = c.path("input");
            }
        }
        if (output == null) {
            throw new LlmException("LLM이 정해진 형식으로 답하지 않았습니다(" + r.purpose().label + ")");
        }
        JsonNode usage = root.path("usage");
        // 단가는 요청한 모델 이름으로 계산한다(답의 model에는 날짜가 붙을 수 있음)
        return new Response(output, r.model(), usage.path("input_tokens").asInt(),
                usage.path("output_tokens").asInt(), millis, false);
    }

    private static String errorType(String body) {
        try {
            return JSON.readTree(body).path("error").path("type").asText("알 수 없는 오류");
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
