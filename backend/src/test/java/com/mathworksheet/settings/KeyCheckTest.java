package com.mathworksheet.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.ocr.MathpixCredentials;
import com.mathworksheet.ocr.MathpixCredentialsProvider;
import com.sun.net.httpserver.HttpServer;

/** 키 연결 시험: 진짜 Mathpix·Claude 대신 테스트 안의 가짜 서버(가짜 키) */
class KeyCheckTest {

    HttpServer server;
    volatile int status;
    volatile String body;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    KeyCheck check(boolean withKeys) {
        MathpixCredentialsProvider mathpix = Mockito.mock(MathpixCredentialsProvider.class);
        LlmCredentialsProvider llm = Mockito.mock(LlmCredentialsProvider.class);
        Mockito.when(mathpix.get()).thenReturn(withKeys ? Optional.of(new MathpixCredentials("id", "test-key-0000")) : Optional.empty());
        Mockito.when(llm.get()).thenReturn(withKeys ? Optional.of("test-llm-0000") : Optional.empty());
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new KeyCheck(mathpix, llm, HttpClient.newHttpClient(), URI.create(base + "/v3/pdf"), URI.create(base + "/v1/models"));
    }

    @Test
    void 키가_맞으면_목록을_받아_정상이다() {
        status = 200;
        body = "{\"pdfs\":[]}";

        assertThat(check(true).mathpix().ok()).isTrue();
        status = 200;
        body = "{\"data\":[]}";
        assertThat(check(true).llm().ok()).isTrue();
    }

    @Test
    void 키_오류는_맞지_않음으로_알린다() {
        status = 401;
        body = "{}";
        assertThat(check(true).llm().message()).contains("키가 맞지 않거나");

        status = 200;
        body = "{\"error\":\"Invalid credentials\",\"error_info\":{\"id\":\"http_unauthorized\"}}";
        assertThat(check(true).mathpix().ok()).isFalse();
    }

    @Test
    void 키가_없거나_서버_오류면_정상이_아니다() {
        assertThat(check(false).mathpix().message()).isEqualTo("키가 없습니다.");
        status = 503;
        body = "";
        assertThat(check(true).llm().message()).contains("잠시");
    }
}
