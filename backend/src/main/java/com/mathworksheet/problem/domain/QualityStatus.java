package com.mathworksheet.problem.domain;

/**
 * 문제 품질 상태(설계서 5장 "문제 품질 상태"). 휴지통은 없다.
 * <ul>
 *   <li>NORMAL: 정상</li>
 *   <li>CHECK: 확인 필요(사유 목록). 자동 선택에서 후순위, 들어가면 미리보기에서 강조</li>
 *   <li>EXCLUDED: 제외(선생님이 시험지에 쓰지 않기로 함). "다시 쓰기"로 되돌린다</li>
 * </ul>
 */
public enum QualityStatus {
    NORMAL, CHECK, EXCLUDED
}
