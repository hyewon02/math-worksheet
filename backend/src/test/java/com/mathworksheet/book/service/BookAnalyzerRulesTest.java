package com.mathworksheet.book.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BookAnalyzerRulesTest {

    @Test
    void 줄_끝이_세로선인_표_조각이_붙은_문제를_찾는다() {
        // 실물(금성): 문제 뒤에 옆 활동 표의 조각이 붙음
        String body = "보기에서 서로 같은 것끼리 짝 지으시오.\n각 |\n(1)\n위치 관계 |\n동위각과 엇각 |";
        assertThat(BookAnalyzer.hasTableFragment(body)).isTrue();
    }

    @Test
    void 번호만_남은_정답은_정답으로_넣지_않고_확인_필요로_둔다() {
        // 실물: 작도·"표시하시오" 문제의 정답지 답이 그림이라 "(1)\n(2)"만 남음
        assertThat(BookAnalyzer.onlyNumbers("(1)\n(2)")).isTrue();
        assertThat(BookAnalyzer.onlyNumbers("(1) 45°\n(2) 24°")).isFalse();
        assertThat(BookAnalyzer.onlyNumbers("360^{\\circ}")).isFalse();
        com.mathworksheet.problem.domain.Problem p = new com.mathworksheet.problem.domain.Problem(
                com.mathworksheet.problem.domain.ProblemType.SHORT, "외각을 표시하시오.", "책", "중1", 1, "6");
        BookAnalyzer.setAnswer(p, "(1)\n(2)");
        assertThat(p.getAnswer()).isNull();
        assertThat(p.qualityReasonList()).anyMatch(r -> r.startsWith("정답이 그림·표"));
    }

    @Test
    void 수식_안의_절댓값_기호와_평범한_문제는_표_조각이_아니다() {
        assertThat(BookAnalyzer.hasTableFragment("\\(|x-3|\\) 의 값을 구하시오.")).isFalse();
        assertThat(BookAnalyzer.hasTableFragment("다음 식의 값을 구하시오.\n\\[\n|a| + |b|\n\\]")).isFalse();
        assertThat(BookAnalyzer.hasTableFragment("다각형의 대각선의 개수를 구하시오.")).isFalse();
    }
}
