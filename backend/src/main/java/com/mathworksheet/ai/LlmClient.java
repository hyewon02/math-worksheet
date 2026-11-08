package com.mathworksheet.ai;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * LLM을 부르는 유일한 통로(CLAUDE.md 절대 원칙 2). 허용 용도는 {@link Purpose}뿐이고, 답은 늘 JSON 스키마로 받는다.
 * 테스트·재생은 가짜 구현이나 {@link CachedLlmClient}의 저장본을 쓴다.
 */
public interface LlmClient {

    /** 허용 용도. 원본 본문·보기·정답지 정답을 바꾸는 용도는 없다 */
    enum Purpose {
        CLASSIFY("난이도·유형 분류"),
        UNIT_TYPES("표준 단원·대표 유형 추천"),
        TOC("목차 해석"),
        SUMMARY("해설 요약·채점 기준"),
        ANSWER_QUOTE("정답 찾기 보조(원문 인용)"),
        VARIANT("변형 문제 생성"),
        SOLVE("독립 풀이"),
        BODY_CHECK("본문 대조(확인 필요 표시만)");

        public final String label;

        Purpose(String label) {
            this.label = label;
        }
    }

    /**
     * @param schemaName 답 형식 이름(영문, 저장본 파일·로그용)
     * @param schema     답 JSON 스키마
     * @param effort     생각 깊이(low·medium·high). 현재 모델은 생각을 끌 수 없어 용도별로 정한다
     */
    /**
     * @param images 문제 그림(PNG). 변형 생성에서 그림 속 숫자를 읽고 그림 틀을 고를 때만 쓴다. 없으면 빈 목록
     */
    record Request(Purpose purpose, String model, String system, String user, String schemaName, JsonNode schema,
                   int maxTokens, String effort, java.util.List<byte[]> images) {

        public Request {
            images = images == null ? java.util.List.of() : java.util.List.copyOf(images);
        }

        public Request(Purpose purpose, String model, String system, String user, String schemaName, JsonNode schema,
                       int maxTokens, String effort) {
            this(purpose, model, system, user, schemaName, schema, maxTokens, effort, java.util.List.of());
        }
    }

    /** @param cached 저장본에서 읽었으면 true(비용 0) */
    record Response(JsonNode output, String model, int inputTokens, int outputTokens, long millis, boolean cached) {

        public double cost() {
            return cached ? 0 : LlmPrices.cost(model, inputTokens, outputTokens);
        }
    }

    Response call(Request request);

    /** 실제 AI 회사를 부르는 구현이라 키가 있어야 하는지(가짜·재생 구현은 false) */
    default boolean needsKey() {
        return false;
    }
}
