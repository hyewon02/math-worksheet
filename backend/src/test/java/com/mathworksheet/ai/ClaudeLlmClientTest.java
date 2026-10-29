package com.mathworksheet.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmClient.Purpose;
import com.mathworksheet.ai.LlmClient.Request;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** 진짜 LLM API 대신 테스트 안에서 띄운 가짜 서버를 부른다. 실제 키도 실제 호출도 없다 */
class ClaudeLlmClientTest {

    @TempDir
    Path dir;

    HttpServer server;
    final List<String> bodies = new ArrayList<>();
    final List<String> keys = new ArrayList<>();
    final AtomicInteger failuresLeft = new AtomicInteger();
    volatile int failStatus = 529;
    volatile String reply = """
            {"model":"claude-haiku-5-5","stop_reason":"end_turn","usage":{"input_tokens":1000,"output_tokens":200},
             "content":[{"type":"thinking","thinking":""},{"type":"text","text":"{\\"difficulty\\":\\"중\\"}"}]}""";
    final List<Duration> sleeps = new ArrayList<>();

    static final ObjectMapper JSON = new ObjectMapper();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", this::handle);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    void handle(HttpExchange ex) throws IOException {
        bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        keys.add(ex.getRequestHeaders().getFirst("x-api-key"));
        boolean fail = failuresLeft.getAndDecrement() > 0;
        byte[] out = (fail ? "{\"error\":{\"type\":\"overloaded_error\"}}" : reply).getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(fail ? failStatus : 200, out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }

    ClaudeLlmClient client(Optional<String> key) {
        return new ClaudeLlmClient(() -> key, HttpClient.newHttpClient(),
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/messages"), Duration.ofSeconds(10), sleeps::add);
    }

    static Request request() throws IOException {
        return new Request(Purpose.CLASSIFY, "claude-haiku-5-5", "지시", "문제", "classify",
                JSON.readTree("{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"difficulty\"],"
                        + "\"properties\":{\"difficulty\":{\"type\":\"string\",\"minLength\":1}}}"), 500, "low");
    }

    @Test
    void JSON_스키마_응답_형식으로_요청하고_생각_블록_뒤의_글을_답으로_받는다() throws IOException {
        LlmClient.Response r = client(Optional.of("sk-test-0000")).call(request());

        assertThat(r.output().path("difficulty").asText()).isEqualTo("중");
        assertThat(r.inputTokens()).isEqualTo(1000);
        assertThat(r.model()).isEqualTo("claude-haiku-5-5");
        assertThat(r.cost()).isEqualTo((1000 * 0.10 + 200 * 0.50) / 1_000_000.0);
        var body = JSON.readTree(bodies.getFirst());
        assertThat(body.has("tool_choice")).isFalse();
        assertThat(body.has("temperature")).isFalse();
        assertThat(body.at("/output_config/effort").asText()).isEqualTo("low");
        assertThat(body.at("/output_config/format/type").asText()).isEqualTo("json_schema");
        // API가 받지 않는 제약은 보낼 때만 뺀다
        assertThat(body.at("/output_config/format/schema/properties/difficulty").has("minLength")).isFalse();
        assertThat(request().schema().at("/properties/difficulty").has("minLength")).isTrue();
        assertThat(keys).containsExactly("sk-test-0000");
    }

    @Test
    void 과부하면_기다렸다가_다시_하고_그래도_안_되면_키_없이_오류를_알린다() throws IOException {
        failuresLeft.set(1);
        assertThat(client(Optional.of("sk-test-0000")).call(request()).output().path("difficulty").asText()).isEqualTo("중");
        assertThat(sleeps).hasSize(1);

        failuresLeft.set(10);
        failStatus = 400;
        assertThatThrownBy(() -> client(Optional.of("sk-test-0000")).call(request()))
                .isInstanceOf(LlmException.class).hasMessageContaining("HTTP 400").hasMessageNotContaining("sk-test");
    }

    @Test
    void 키가_없으면_부르지_않는다() {
        assertThatThrownBy(() -> client(Optional.empty()).call(request())).hasMessageContaining("LLM 키가 없습니다");
        assertThat(bodies).isEmpty();
    }

    @Test
    void 같은_요청은_저장본을_쓰고_상한에_닿으면_더_부르지_않는다() throws IOException {
        var budget = new CachedLlmClient.Budget(1, 10);
        var cached = new CachedLlmClient(client(Optional.of("sk-test-0000")), dir, budget);
        cached.call(request());
        LlmClient.Response again = cached.call(request());

        assertThat(again.cached()).isTrue();
        assertThat(again.cost()).isZero();
        assertThat(bodies).hasSize(1);
        Request other = new Request(Purpose.CLASSIFY, "claude-haiku-5-5", "지시", "다른 문제", "classify", request().schema(), 500, "low");
        assertThatThrownBy(() -> cached.call(other)).isInstanceOf(LlmBudgetException.class);
        assertThat(bodies).hasSize(1);

        var replay = new CachedLlmClient(null, dir, new CachedLlmClient.Budget(0, 0));
        assertThat(replay.call(request()).cached()).isTrue();
        assertThatThrownBy(() -> replay.call(other)).hasMessageContaining("재생 모드");
    }

    @Test
    void 키는_설정_파일_로컬_설정_환경_변수_순서로_읽고_가려서_보인다() {
        var p = new LlmCredentialsProvider(dir.resolve("없음.json"), "your_api_key", k -> "sk-env-1234");
        assertThat(p.get()).contains("sk-env-1234");
        assertThat(new LlmCredentialsProvider(null, "sk-local-9999", k -> "sk-env-1234").get()).contains("sk-local-9999");
        assertThat(LlmCredentialsProvider.mask("sk-env-1234")).isEqualTo("••••1234");
    }
}
