package com.mathworksheet.worksheet.domain;

/**
 * 유형 연습지 배치(v2 5단계): 문항 앞 회차 제목과 문제 위 유형 이름. 문제 내용이 아니라 문제지 배치 정보다.
 *
 * @param sectionTitle 이 문항 앞에 넣을 회차 제목(예: "유사문제 1회"). 있으면 문제 번호가 1부터 다시 시작한다. 없으면 null
 * @param typeLabel    문제 위 테두리 안 작은 글씨의 유형 이름. 없으면 null
 */
public record ItemLabel(String sectionTitle, String typeLabel) {

    public static final ItemLabel NONE = new ItemLabel(null, null);
}
