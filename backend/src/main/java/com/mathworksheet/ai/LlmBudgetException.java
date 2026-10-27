package com.mathworksheet.ai;

/** 실행 상한(호출 수·비용)에 닿음. 이어서 부르지 말고 실행을 멈춘다 */
public class LlmBudgetException extends LlmException {

    public LlmBudgetException(String message) {
        super(message);
    }
}
