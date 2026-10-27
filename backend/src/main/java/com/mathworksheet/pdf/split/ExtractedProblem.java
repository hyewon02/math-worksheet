package com.mathworksheet.pdf.split;

import java.util.List;

import com.mathworksheet.pdf.layout.MathpixPage.Region;

/**
 * PDF에서 자동으로 나눈 문제 하나(설계서 5장 A-4). 본문은 Mathpix 줄 글자를 이어 붙인 것뿐이다(글자 불변).
 *
 * @param lesson        소단원 제목(구역 머리에서 본 마지막 소단원)
 * @param section       구역 이름. "문제 N" 표시가 붙은 본문 문제는 "문제"
 * @param number        문제 번호(정수). 정답 매칭 열쇠의 일부
 * @param label         책에 적힌 번호 그대로(예: "01", "문제 9", "12")
 * @param page          시작 쪽(파일 안 쪽)
 * @param printedPage   시작 쪽의 인쇄 쪽 번호(모르면 null)
 * @param body          본문(번호 표시는 뗌). 그림 자리는 {@code [그림:p{쪽}_{n}]}
 * @param markers       보기·하위 문항 판정
 * @param difficulty    책의 난이도 표시 원문(예: "●●○", "●●●○○", "기초 문제"), 없으면 null
 * @param essay         서술형 표시가 있음
 * @param group         공통 지문 묶음 범위(예: "3~4"), 없으면 null
 * @param figures       그림 영역
 * @param pages         걸친 쪽(파일 안 쪽)
 * @param minConfidence 본문 줄의 가장 낮은 글자 신뢰도
 * @param issues        확인 필요 사유
 */
public record ExtractedProblem(String lesson, String section, int number, String label, int page, Integer printedPage,
                               String body, Markers markers, String difficulty, boolean essay, String group,
                               List<Figure> figures, List<Integer> pages, double minConfidence, List<String> issues) {

    public enum MarkerKind {
        /** 보기 ①~⑤ */
        CHOICES,
        /** 하위 문항 ⑴⑵ */
        SUBQUESTIONS,
        NONE
    }

    /**
     * @param count   (1)(2)… 줄 수
     * @param guessed 글자 층으로 확인하지 못해 문맥으로 추정함
     */
    public record Markers(MarkerKind kind, int count, boolean guessed) {
    }

    public record Figure(String marker, int page, Region region) {
    }
}
