package com.mathworksheet.book.domain;

/** 책 등록 작업 상태(설계서 5장 상태 전이): 먼저 변환 중 / 단원 확인 대기 / 변환 중 / 분석 중 / 유형 확인 대기 / 완료 / 실패 */
public enum ImportState {
    PRE_CONVERT, UNIT_CHECK, CONVERT, ANALYZE, TYPE_CHECK, DONE, FAILED
}
