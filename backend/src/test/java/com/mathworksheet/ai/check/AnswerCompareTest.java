package com.mathworksheet.ai.check;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AnswerCompareTest {

    static boolean same(String a, String b) {
        return AnswerCompare.compare(a, b).same();
    }

    @Test
    void 분수_소수_파이_식은_값으로_비교한다() {
        assertThat(same("\\(\\frac{1}{2}\\)", "0.5")).isTrue();
        assertThat(same("\\(2 \\pi\\)", "2π")).isTrue();
        assertThat(same("\\(\\frac{32}{3} \\pi \\mathrm{~cm}^{3}\\)", "32π/3 cm³")).isTrue();
        assertThat(same("\\(3\\sqrt{2}\\)", "\\(\\sqrt{18}\\)")).isTrue();
        assertThat(same("\\(72-18 \\pi\\)", "72 - 18π")).isTrue();
        assertThat(same("\\(\\frac{1}{3}\\)", "0.33")).isFalse();
    }

    @Test
    void 단위와_이름_붙은_등식의_왼쪽은_떼고_비교한다() {
        assertThat(same("\\(\\angle x=36^{\\circ}\\)", "36°")).isTrue();
        assertThat(same("\\(1179\\left(\\mathrm{~cm}^{3}\\right)\\)", "1179 cm³")).isTrue();
        assertThat(same("54(개)", "54")).isTrue();
        assertThat(same("x=4", "4")).isTrue();
        assertThat(same("120°", "130°")).isFalse();
    }

    @Test
    void 하위_문항은_각각_비교하고_개수가_다르면_다르다() {
        assertThat(same("(1) 108° (2) 135° (3) 150°", "⑴ 108° ⑵ 135° ⑶ 150°")).isTrue();
        assertThat(AnswerCompare.compare("(1) 5 (2) 24", "(1) 5 (2) 25").reason()).startsWith("(2) 값이 다름");
        assertThat(same("(1) 5 (2) 24", "5")).isFalse();
    }

    @Test
    void 값이_여럿이면_순서와_상관없이_맞추고_글자_답은_공백을_무시한다() {
        assertThat(same("ㄱ, ㄷ", "ㄷ,ㄱ")).isTrue();
        assertThat(same("정 팔각형", "정팔각형")).isTrue();
        assertThat(same("(1) × (2) ○", "（1）×\n（2）◯")).isTrue();
        assertThat(same("ㄱ, ㄷ", "ㄱ, ㄹ")).isFalse();
    }

    @Test
    void 계산식째_적힌_답과_이름_붙은_답은_값으로_비교한다() {
        assertThat(same("(1) \\(\\frac{12 \\times(12-3)}{2}=54\\) (개) (2) 30°", "(1) 54개 (2) 30°")).isTrue();
        assertThat(same("원주: \\(8 \\pi \\mathrm{~cm}\\), 원의 넓이: \\(16 \\pi \\mathrm{~cm}^{2}\\)", "원주: 8π cm, 넓이: 16π cm²")).isTrue();
    }

    @Test
    void 정답지가_다른_표기를_또는으로_함께_적었으면_어느_쪽과_같아도_된다() {
        assertThat(same("(1) \\(\\angle \\mathrm{BOC}\\) (또는 \\(\\angle \\mathrm{COB}\\) ) (2) 5", "(1) ∠COB (2) 5")).isTrue();
        assertThat(same("∠BOC (또는 ∠COB)", "∠BOC")).isTrue();
        assertThat(same("∠BOC (또는 ∠COB)", "∠AOB")).isFalse();
    }

    @Test
    void 쓰는_순서만_다른_문자식은_같은_답으로_본다() {
        assertThat(same("\\(\\frac{a}{3}\\)", "\\(\\frac{1}{3}a\\)")).isTrue();
        assertThat(same("(1) \\(2 \\pi r\\) (2) \\(r l\\)", "(1) 2rπ (2) lr")).isTrue();
        assertThat(same("2a", "a+a")).isTrue();
    }

    @Test
    void 값이나_문자가_다른_문자식은_다른_답이다() {
        assertThat(same("\\(\\frac{a}{3}\\)", "\\(\\frac{a}{6}\\)")).isFalse();
        assertThat(same("\\(\\frac{a}{3}\\)", "\\(\\frac{b}{3}\\)")).isFalse();
        assertThat(same("\\(a^{2}\\)", "\\(2a\\)")).isFalse();
    }
}
