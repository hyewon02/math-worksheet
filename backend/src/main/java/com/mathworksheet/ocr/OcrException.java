package com.mathworksheet.ocr;

/**
 * OCR 호출 실패. retryable=false(인증·결제 오류)는 재시도하지 않고 키 확인 안내로 보낸다(5장).
 */
public class OcrException extends RuntimeException {

    private final boolean retryable;
    private final boolean keyProblem;

    public OcrException(String message, boolean retryable, Throwable cause) {
        this(message, retryable, false, cause);
    }

    /** @param keyProblem 키가 없거나 맞지 않거나 결제로 막힘. 화면에 "API 키를 확인하세요"를 띄운다(10장) */
    public OcrException(String message, boolean retryable, boolean keyProblem, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
        this.keyProblem = keyProblem;
    }

    public static OcrException keyProblem(String message) {
        return new OcrException(message, false, true, null);
    }

    public boolean isRetryable() {
        return retryable;
    }

    public boolean isKeyProblem() {
        return keyProblem;
    }
}
