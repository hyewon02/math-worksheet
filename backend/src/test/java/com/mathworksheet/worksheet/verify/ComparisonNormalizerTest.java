package com.mathworksheet.worksheet.verify;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ComparisonNormalizerTest {

    @Test
    void 글자는_공백만_지운다() {
        assertThat(ComparisonNormalizer.text(" 함수 의\n최솟값은? ")).isEqualTo("함수의최솟값은?");
    }

    @Test
    void dfrac은_frac으로_본다() {
        assertThat(ComparisonNormalizer.math("\\dfrac{1}{3}")).isEqualTo(ComparisonNormalizer.math("\\frac{1}{3}"));
    }

    @Test
    void left와_right는_지운다() {
        assertThat(ComparisonNormalizer.math("\\left(3x^{2}-2x\\right)")).isEqualTo(ComparisonNormalizer.math("(3x^2-2x)"));
    }

    @Test
    void 글자_하나를_감싼_중괄호는_지운다() {
        assertThat(ComparisonNormalizer.math("a_{n}=x^{2}")).isEqualTo("a_n=x^2");
        assertThat(ComparisonNormalizer.math("\\sqrt{{5}}")).isEqualTo("\\sqrt5");
    }

    @Test
    void 이스케이프된_중괄호는_남긴다() {
        assertThat(ComparisonNormalizer.math("\\{1\\}")).isEqualTo("\\{1\\}");
        assertThat(ComparisonNormalizer.math("\\{a_{n}\\}")).isEqualTo("\\{a_n\\}");
    }

    @Test
    void 폭_없는_공백도_공백으로_본다() {
        assertThat(ComparisonNormalizer.text("미만\u200B")).isEqualTo("미만");
    }

    @Test
    void Word를_거친_cases는_원래_cases와_같게_본다() {
        String original = "f(x)=\\begin{cases} x+a & (x<1) \\\\ x^{2}-2 & (x \\geq 1) \\end{cases}";
        String roundtrip = "f(x) = \\left\\{ \\begin{matrix}\nx + a & (x < 1) \\\\\nx^{2} - 2 & (x \\geq 1)\n\\end{matrix} \\right.\\ ";

        assertThat(ComparisonNormalizer.math(roundtrip)).isEqualTo(ComparisonNormalizer.math(original));
    }

    @Test
    void cases가_아닌_matrix는_그대로_둔다() {
        assertThat(ComparisonNormalizer.math("\\begin{matrix}a\\end{matrix}")).isEqualTo("\\begin{matrix}a\\end{matrix}");
    }

    @Test
    void 바로_선_글자_mathrm은_비교에서_뺀다() {
        // Pandoc docx 읽기가 Word의 바로 선 글자를 \mathrm으로 되살리지 못한다(10-31 사용자 승인)
        assertThat(ComparisonNormalizer.math("\\overline{\\mathrm{AB}}")).isEqualTo(ComparisonNormalizer.math("\\overline{AB}"));
        // Word를 거쳐 돌아온 모양과 같아야 한다. 첨자가 붙은 묶음은 중괄호를 남긴다({cm}^3과 cm^3은 뜻이 다르다)
        assertThat(ComparisonNormalizer.math("84 \\pi\\left(\\mathrm{~cm}^{3}\\right)"))
                .isEqualTo(ComparisonNormalizer.math("84\\pi\\left( {\\ cm}^{3} \\right)"))
                .isNotEqualTo(ComparisonNormalizer.math("84\\pi(cm^{3})"));
        assertThat(ComparisonNormalizer.math("\\mathrm A+\\mathrmB")).isEqualTo(ComparisonNormalizer.math("A+B"));
    }

    @Test
    void 호는_Word를_거친_호_표기와_같고_직선_기호와는_다르다() {
        // Word를 거치면 \overparen{AB}가 위에 둥근 호(U+23DC)를 얹은 모양으로 돌아온다(11-01 사용자 승인)
        assertThat(ComparisonNormalizer.math("\\overparen{\\mathrm{AB}}"))
                .isEqualTo(ComparisonNormalizer.math("\\overset{\u23DC}{AB}"))
                .isNotEqualTo(ComparisonNormalizer.math("\\overline{AB}"));
        assertThat(ComparisonNormalizer.math("\\overset{\u00AF}{AB}")).isNotEqualTo(ComparisonNormalizer.math("\\overparen{AB}"));
    }

    @Test
    void 직선_기호는_Word를_거친_표기와_같고_반직선_선분과는_다르다() {
        assertThat(ComparisonNormalizer.math("\\overleftrightarrow{\\mathrm{AB}}"))
                .isEqualTo(ComparisonNormalizer.math("\\overset{\\overleftrightarrow{}}{AB}"))
                .isNotEqualTo(ComparisonNormalizer.math("\\overrightarrow{AB}"))
                .isNotEqualTo(ComparisonNormalizer.math("\\overline{AB}"));
    }

    @Test
    void stackrel은_overset과_같다() {
        assertThat(ComparisonNormalizer.math("\\stackrel{\\circ}{=}")).isEqualTo(ComparisonNormalizer.math("\\overset{\\circ}{=}"));
    }

    @Test
    void 수식_안_물결표는_공백이고_bigtriangleup은_triangle이다() {
        assertThat(ComparisonNormalizer.math("12~cm")).isEqualTo(ComparisonNormalizer.math("12 cm"));
        assertThat(ComparisonNormalizer.math("\\bigtriangleup ABC")).isEqualTo(ComparisonNormalizer.math("\\triangle\\mathrm{ABC}"));
    }

    @Test
    void 새_규칙도_글자가_다르면_불일치로_남긴다() {
        assertThat(ComparisonNormalizer.math("\\mathrm{AB}")).isNotEqualTo(ComparisonNormalizer.math("AC"));
        assertThat(ComparisonNormalizer.math("\\triangle ABC")).isNotEqualTo(ComparisonNormalizer.math("\\angle ABC"));
        assertThat(ComparisonNormalizer.math("\\mathbf{A}")).isNotEqualTo(ComparisonNormalizer.math("A"));
    }

    @Test
    void 정규화_규칙에_없는_차이는_그대로_남는다() {
        assertThat(ComparisonNormalizer.math("x^{2}")).isNotEqualTo(ComparisonNormalizer.math("x^{3}"));
        assertThat(ComparisonNormalizer.math("\\geq")).isNotEqualTo(ComparisonNormalizer.math("\\ge"));
        assertThat(ComparisonNormalizer.math("\\leftarrow")).isEqualTo("\\leftarrow");
    }
}
