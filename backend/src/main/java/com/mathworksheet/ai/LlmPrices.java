package com.mathworksheet.ai;

import java.util.Map;

/**
 * 모델별 단가(달러 / 백만 토큰, 입력·출력). 2026-10-27 Anthropic 요금표 기준. 사용량·비용 표시와 실행 상한 계산에만 쓴다.
 */
public final class LlmPrices {

    record Price(double input, double output) {
    }

    private static final Map<String, Price> PRICES = Map.of(
            "claude-opus-5-5", new Price(4, 20),
            "claude-sonnet-5-5", new Price(2, 10),
            "claude-haiku-5-5", new Price(0.10, 0.50));

    private LlmPrices() {
    }

    public static boolean known(String model) {
        return PRICES.containsKey(model);
    }

    public static double cost(String model, long inputTokens, long outputTokens) {
        Price p = PRICES.get(model);
        if (p == null) {
            throw new LlmException("단가를 모르는 모델입니다: " + model);
        }
        return (inputTokens * p.input() + outputTokens * p.output()) / 1_000_000.0;
    }
}
