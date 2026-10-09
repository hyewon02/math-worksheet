package com.mathworksheet.ocr.service;

/**
 * 업로드 묶음의 사진들을 OCR 대기열에 넣음. 같은 트랜잭션 안에서 발행되며, 문제 나누기가 받아 빈 초안을 미리 만든다
 * (작업 스레드들이 동시에 초안을 처음 만들다 부딪히지 않게).
 */
public record OcrQueuedEvent(Long batchId) {
}
