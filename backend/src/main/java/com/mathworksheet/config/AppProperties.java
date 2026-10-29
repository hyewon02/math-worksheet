package com.mathworksheet.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 앱 설정. 런타임 데이터는 설치 폴더가 아닌 %APPDATA%\MathWorksheet 아래에 둔다(10장).
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Path dataDir, Mathpix mathpix, Pandoc pandoc, String academyName, Ocr ocr, Pdf pdf) {

    public AppProperties {
        if (ocr == null) {
            ocr = new Ocr(null, null);
        }
        if (pdf == null) {
            pdf = new Pdf(null, null, 0);
        }
    }

    /**
     * 책 등록의 PDF 변환(설계서 4장).
     *
     * @param converter    "mathpix"(기본) 또는 "replay"(개발용: 저장해 둔 변환 결과만 쓴다. Mathpix를 부르지 않음)
     * @param replayDir    replay가 읽는 저장 폴더(파일 해시 + 쪽, output/pdf-eval/cache 형식)
     * @param maxNewPages  등록 작업 한 번에 새로 변환해도 되는 쪽 수 상한(0이면 1000)
     */
    public record Pdf(String converter, Path replayDir, int maxNewPages) {

        public Pdf {
            converter = converter == null || converter.isBlank() ? "mathpix" : converter;
            maxNewPages = maxNewPages <= 0 ? 1000 : maxNewPages;
        }
    }

    /**
     * OCR 엔진 선택. v1(사진, v3/text) 엔진이며 1단계에서 PDF 변환(v3/pdf)으로 바뀐다(설계서 13장).
     *
     * @param engine    "mathpix"(기본) 또는 "replay"(개발용: 저장해 둔 원문을 지문으로 찾아 돌려준다. Mathpix를 부르지 않음)
     * @param replayDir replay 엔진이 읽는 폴더({sha256}.json)
     */
    public record Ocr(String engine, Path replayDir) {

        public Ocr {
            engine = engine == null || engine.isBlank() ? "mathpix" : engine;
        }
    }

    /** 개발용 키. application-local.yml로만 채운다. 학원 키는 설정 화면에 넣는다. */
    public record Mathpix(String appId, String appKey) {
    }

    /**
     * @param path    개발 PC는 PATH의 "pandoc", 배포본은 설치 폴더의 pandoc.exe 경로
     * @param timeout 문제지 한 장 변환 제한 시간
     */
    public record Pandoc(String path, Duration timeout) {
    }
}
