package com.mathworksheet.ocr;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.mathworksheet.config.AppProperties;

/** OCR 엔진과 작업 스레드를 빈으로 묶는다. 엔진은 Spring에 의존하지 않아 CLI에서도 그대로 쓴다 */
@Configuration
public class OcrConfig {

    private static final Logger log = LoggerFactory.getLogger(OcrConfig.class);

    @Bean
    OcrEngine ocrEngine(AppProperties properties, MathpixCredentialsProvider credentials) {
        AppProperties.Ocr ocr = properties.ocr();
        if ("replay".equals(ocr.engine())) {
            if (ocr.replayDir() == null) {
                throw new IllegalStateException("app.ocr.replay-dir이 필요합니다");
            }
            log.warn("개발용 재생 엔진을 씁니다. Mathpix를 부르지 않고 {}의 저장본을 돌려줍니다", ocr.replayDir().toAbsolutePath());
            return new ReplayOcrEngine(ocr.replayDir());
        }
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return new MathpixOcrEngine(credentials::get, http, MathpixOcrEngine.ENDPOINT, Duration.ofSeconds(60));
    }

    /** 사진 2~4장을 동시에 처리한다(설계서 5장 2단계) */
    @Bean(destroyMethod = "shutdownNow")
    ExecutorService ocrExecutor(AppProperties properties) {
        return Executors.newFixedThreadPool(properties.ocr().workers(), Thread.ofPlatform().name("ocr-", 1).factory());
    }
}
