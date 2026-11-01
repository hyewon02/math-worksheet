package com.mathworksheet.variant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VariantServiceRulesTest {

    @Test
    void AI가_쓴_변형_글의_첨자_명령어는_중괄호로_감싼다() {
        // Word를 거치면 1260^{\circ}로 돌아와 역변환 비교가 어긋났다(11-01 실제 연습지)
        assertThat(VariantService.braced("\\(1260^\\circ\\)와 \\(a_\\alpha\\)")).isEqualTo("\\(1260^{\\circ}\\)와 \\(a_{\\alpha}\\)");
        assertThat(VariantService.braced("\\(360^{\\circ}\\), \\(x^2\\)")).isEqualTo("\\(360^{\\circ}\\), \\(x^2\\)");
        assertThat(VariantService.braced(null)).isNull();
    }
}
