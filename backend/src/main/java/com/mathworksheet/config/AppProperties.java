package com.mathworksheet.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 앱 설정. 런타임 데이터는 설치 폴더가 아닌 %APPDATA%\MathWorksheet 아래에 둔다(10장).
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Path dataDir, Mathpix mathpix, Pandoc pandoc, String academyName, Ocr ocr, Pdf pdf, Llm llm) {

    public AppProperties {
        if (ocr == null) {
            ocr = new Ocr(null, null);
        }
        if (pdf == null) {
            pdf = new Pdf(null, null, 0);
        }
        if (llm == null) {
            llm = new Llm(null, 0, 0, 0, 0, 0, null);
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

    /**
     * LLM(설계서 4장). 키는 {@code LlmCredentialsProvider}로만 읽는다(설정 화면 > application-local.yml > 환경 변수).
     *
     * @param apiKey          개발자 키(application-local.yml의 app.llm.api-key). 코드·로그에 남기지 않는다
     * @param maxDollarsPerBook 책 한 권 등록의 AI 비용 상한(0이면 2달러)
     * @param maxCallsPerBook   책 한 권 등록의 AI 호출 수 상한(0이면 3000)
     */
    /**
     * @param maxDollarsPerBook    책 한 권 AI 비용 상한의 최솟값. 실제 상한은 문제 수 × maxDollarsPerProblem과 큰 쪽
     *                             (문제집처럼 문제가 많은 책도 중간에 멈추지 않게)
     * @param maxDollarsPerProblem 문제당 비용 상한(샘플 실측 약 $0.0025, 넉넉히 기본 $0.01)
     * @param concurrency          문제 AI 처리를 동시에 몇 개씩 부를지(기본 4)
     * @param maxDollarsPerVariantRun 시험지 하나의 변형 생성 비용 상한(기본 $1)
     * @param bodyCheckModel       AI 본문 대조 모델(비우면 기본값. 11-07 시험에서 모델 비교용)
     */
    public record Llm(String apiKey, double maxDollarsPerBook, int maxCallsPerBook, double maxDollarsPerProblem,
                      int concurrency, double maxDollarsPerVariantRun, String bodyCheckModel) {

        public Llm {
            maxDollarsPerBook = maxDollarsPerBook <= 0 ? 2.0 : maxDollarsPerBook;
            maxCallsPerBook = maxCallsPerBook <= 0 ? 3000 : maxCallsPerBook;
            maxDollarsPerProblem = maxDollarsPerProblem <= 0 ? 0.01 : maxDollarsPerProblem;
            concurrency = concurrency <= 0 ? 4 : concurrency;
            maxDollarsPerVariantRun = maxDollarsPerVariantRun <= 0 ? 1.0 : maxDollarsPerVariantRun;
        }

        /** 문제 n개짜리 책의 비용 상한 */
        public double dollarsFor(int problems) {
            return Math.max(maxDollarsPerBook, problems * maxDollarsPerProblem);
        }

        /** 문제 n개짜리 책의 호출 상한(문제당 약 2.6회 실측, 넉넉히 8회) */
        public int callsFor(int problems) {
            return Math.max(maxCallsPerBook, problems * 8);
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
