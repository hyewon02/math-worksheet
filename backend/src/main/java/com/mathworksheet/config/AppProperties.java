package com.mathworksheet.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 앱 설정. 런타임 데이터는 설치 폴더가 아닌 %APPDATA%\MathWorksheet 아래에 둔다(10장).
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Path dataDir, Mathpix mathpix, Pandoc pandoc, String academyName, Ocr ocr) {

    public AppProperties {
        if (ocr == null) {
            ocr = new Ocr(null, null, 0, null);
        }
    }

    /**
     * OCR 작업 대기열(설계서 5장 2단계).
     *
     * @param engine    "mathpix"(기본) 또는 "replay"(개발용: 저장해 둔 원문을 사진 지문으로 찾아 돌려준다. Mathpix를 부르지 않음)
     * @param replayDir replay 엔진이 읽는 폴더({sha256}.json)
     * @param workers   동시에 처리하는 사진 수(2~4)
     * @param worker    false면 대기열을 자동으로 돌리지 않는다(테스트가 직접 돌린다)
     */
    public record Ocr(String engine, Path replayDir, int workers, Boolean worker) {

        public Ocr {
            engine = engine == null || engine.isBlank() ? "mathpix" : engine;
            workers = workers <= 0 ? 3 : Math.clamp(workers, 1, 4);
            worker = worker == null || worker;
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
