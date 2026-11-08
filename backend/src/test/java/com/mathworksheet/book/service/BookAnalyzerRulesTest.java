package com.mathworksheet.book.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BookAnalyzerRulesTest {

    @Test
    void 줄_끝이_세로선인_표_조각이_붙은_문제를_찾는다() {
        // 실물(출판사 C): 문제 뒤에 옆 활동 표의 조각이 붙음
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

    private static com.mathworksheet.pdf.answer.AnswerEntry entry(String text, boolean quick) {
        return new com.mathworksheet.pdf.answer.AnswerEntry("머리", "머리", 1, 2, true, 0, 1, "1", false, text, quick, null, 1, java.util.List.of());
    }

    private static com.mathworksheet.pdf.answer.AnswerMatcher.Match match(com.mathworksheet.pdf.answer.AnswerEntry quick,
                                                                         com.mathworksheet.pdf.answer.AnswerEntry explanation) {
        return new com.mathworksheet.pdf.answer.AnswerMatcher.Match(null, quick, explanation,
                new com.mathworksheet.pdf.answer.FinalAnswer.Result(null, com.mathworksheet.pdf.answer.FinalAnswer.Method.NONE), java.util.List.of());
    }

    @org.junit.jupiter.api.Test
    void 정답지에_짧은_답만_있으면_해설_요약을_부르지_않는다() {
        org.assertj.core.api.Assertions.assertThat(BookAiStep.needsSummary(match(entry("110°", true), null), false)).isFalse();
        org.assertj.core.api.Assertions.assertThat(BookAiStep.needsSummary(match(entry("110°", true), entry("  ", false)), false)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void 풀이가_있거나_서술형이면_해설_요약을_부른다() {
        org.assertj.core.api.Assertions.assertThat(BookAiStep.needsSummary(match(null, entry("따라서 답은 110°이다.", false)), false)).isTrue();
        org.assertj.core.api.Assertions.assertThat(BookAiStep.needsSummary(match(entry("110°", true), null), true)).isTrue();
    }

    @org.junit.jupiter.api.Test
    void 그림_영역_안의_가장_작은_글자_크기를_읽는다() {
        var region = new com.mathworksheet.pdf.layout.MathpixPage.Region(100, 100, 200, 200);
        var lines = java.util.List.of(
                new com.mathworksheet.pdf.inspect.TextLine("안쪽", 110, 110, 20, 5, 7.1, false),
                new com.mathworksheet.pdf.inspect.TextLine("안쪽 큰 글자", 110, 150, 20, 5, 8.5, false),
                new com.mathworksheet.pdf.inspect.TextLine("바깥", 400, 400, 20, 5, 3.0, false));
        org.assertj.core.api.Assertions.assertThat(BookAnalyzer.minTextPt(lines, region, 1.0)).isEqualTo(7.1);
    }

    @org.junit.jupiter.api.Test
    void 그림_안에_글자_층이_없으면_글자_크기를_모른다() {
        var region = new com.mathworksheet.pdf.layout.MathpixPage.Region(100, 100, 200, 200);
        org.assertj.core.api.Assertions.assertThat(BookAnalyzer.minTextPt(java.util.List.of(), region, 1.0)).isNull();
    }
}
