package com.mathworksheet.ocr.domain;

/** OCR 작업 상태(설계서 5장 "상태 전이: OCR 작업"): 대기 → 처리 중 → 완료 / 실패 */
public enum OcrJobStatus {
    WAITING, RUNNING, DONE, FAILED
}
