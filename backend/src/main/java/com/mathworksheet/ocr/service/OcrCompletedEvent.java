package com.mathworksheet.ocr.service;

/**
 * 사진 1장의 OCR 원문이 저장됨. 같은 트랜잭션 안에서 발행되며, 문제 나누기가 받아 경계 추천을 만든다.
 */
public record OcrCompletedEvent(Long imageId) {
}
