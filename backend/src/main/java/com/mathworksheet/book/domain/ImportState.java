package com.mathworksheet.book.domain;

/** 책 등록 작업 상태(설계서 5장 상태 전이): 단원 확인 대기 / 변환 중 / 구역 확인 대기 / 분석 중 / 유형 확인 대기 / 완료 / 실패 */
public enum ImportState {
    UNIT_CHECK, CONVERT, SECTION_CHECK, ANALYZE, TYPE_CHECK, DONE, FAILED
}
