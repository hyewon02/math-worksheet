package com.mathworksheet.settings;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.ocr.MathpixCredentialsProvider;
import com.mathworksheet.pdf.convert.MathpixPdfConverter;

/**
 * 키 연결 시험(6-3): 돈이 들지 않는 요청으로 키가 맞는지만 본다.
 * Mathpix는 변환 목록(한 개)을, Claude는 모델 목록을 물어 상태 코드만 본다(401·403이면 키 오류). 키와 받은 내용은 응답·로그에 넣지 않는다.
 * (11-08 실측: 없는 변환 번호를 물으면 키가 맞아도 404 "Unknown or unauthorized pdfId"라 쓸 수 없음)
 */
@Component
public class KeyCheck {

    public record Result(boolean ok, String message) {
    }

    private final MathpixCredentialsProvider mathpix;
    private final LlmCredentialsProvider llm;
    private final HttpClient http;
    private final URI mathpixBase;
    private final URI claudeModels;

    @org.springframework.beans.factory.annotation.Autowired
    public KeyCheck(MathpixCredentialsProvider mathpix, LlmCredentialsProvider llm) {
        this(mathpix, llm, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build(), MathpixPdfConverter.BASE,
                URI.create("https://api.anthropic.com/v1/models"));
    }

    KeyCheck(MathpixCredentialsProvider mathpix, LlmCredentialsProvider llm, HttpClient http, URI mathpixBase, URI claudeModels) {
        this.mathpix = mathpix;
        this.llm = llm;
        this.http = http;
        this.mathpixBase = mathpixBase;
        this.claudeModels = claudeModels;
    }

    public Result mathpix() {
        var key = mathpix.get();
        if (key.isEmpty()) {
            return new Result(false, "키가 없습니다.");
        }
        HttpRequest r = HttpRequest.newBuilder(URI.create(mathpixBase.toString().replaceFirst("/pdf$", "/pdf-results") + "?per_page=1"))
                .timeout(Duration.ofSeconds(20))
                .header("app_id", key.get().appId())
                .header("app_key", key.get().appKey())
                .GET().build();
        return judge(r, "Mathpix");
    }

    public Result llm() {
        var key = llm.get();
        if (key.isEmpty()) {
            return new Result(false, "키가 없습니다.");
        }
        HttpRequest r = HttpRequest.newBuilder(claudeModels)
                .timeout(Duration.ofSeconds(20))
                .header("x-api-key", key.get())
                .header("anthropic-version", "2023-06-01")
                .GET().build();
        return judge(r, "AI(Claude)");
    }

    private Result judge(HttpRequest r, String who) {
        try {
            HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
            int code = res.statusCode();
            if (code == 401 || code == 403 || res.body().contains("Invalid credentials")) {
                return new Result(false, who + " 키가 맞지 않거나 사용이 중지되었습니다.");
            }
            if (code >= 500) {
                return new Result(false, who + " 서버가 잠시 응답하지 않습니다(" + code + "). 잠시 뒤 다시 시험해 주세요.");
            }
            if (code != 200) {
                return new Result(false, who + " 응답이 예상과 다릅니다(" + code + "). 잠시 뒤 다시 시험해 주세요.");
            }
            return new Result(true, who + " 연결 정상");
        } catch (IOException e) {
            return new Result(false, who + "에 연결할 수 없습니다. 인터넷 연결을 확인해 주세요.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(false, "시험이 중단되었습니다.");
        }
    }
}
