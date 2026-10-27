package com.mathworksheet.ai;

/** LLM 호출 실패. 메시지에 키나 요청 본문을 넣지 않는다 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
