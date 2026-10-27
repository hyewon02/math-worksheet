package com.mathworksheet.pdf.answer;

import java.util.List;

/**
 * 정답지에서 읽은 번호 하나의 답(설계서 5장 A-6, 6장 AnswerSource). 글자는 Mathpix 원문 그대로다.
 *
 * @param head      정답지 구역 머리 원문(예: "문제 / 수학 역량 기르기 190쪽~196쪽")
 * @param name      구역 머리의 이름 부분(예: "문제 / 수학 역량 기르기")
 * @param pageFrom  구역 머리가 가리키는 교과서 인쇄 쪽(처음)
 * @param pageTo    구역 머리가 가리키는 교과서 인쇄 쪽(끝). 한 쪽만 적힌 머리는 3쪽 뒤까지로 본다
 * @param explicit  머리에 쪽 범위가 적혀 있음(한 쪽만 적힌 머리보다 믿을 만하다)
 * @param series    같은 머리 안에서 번호가 1부터 다시 시작할 때마다 늘어나는 묶음 번호(예: O, X 답 1~5 다음 문제 답 1~11)
 * @param number    번호
 * @param label     적힌 번호 그대로(예: "02", "문제 5")
 * @param labeled   "문제 N" 표시가 붙음
 * @param text      답·풀이 원문(번호는 뗌)
 * @param quick     한 줄짜리 짧은 답(빠른 정답표 칸 등)
 * @param rubric    서술형 채점 기준 표 원문(없으면 null)
 * @param answerPage 정답 파일 안 쪽
 * @param issues    확인 필요 사유(번호–답 경계 등)
 */
public record AnswerEntry(String head, String name, int pageFrom, int pageTo, boolean explicit, int series, int number,
                          String label, boolean labeled,
                          String text, boolean quick, String rubric, int answerPage, List<String> issues) {

    public boolean covers(int printedPage) {
        return printedPage >= pageFrom && printedPage <= pageTo;
    }
}
