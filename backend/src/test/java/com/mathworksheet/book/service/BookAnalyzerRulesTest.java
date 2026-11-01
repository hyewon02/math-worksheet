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
    void 수식_안의_절댓값_기호와_평범한_문제는_표_조각이_아니다() {
        assertThat(BookAnalyzer.hasTableFragment("\\(|x-3|\\) 의 값을 구하시오.")).isFalse();
        assertThat(BookAnalyzer.hasTableFragment("다음 식의 값을 구하시오.\n\\[\n|a| + |b|\n\\]")).isFalse();
        assertThat(BookAnalyzer.hasTableFragment("다각형의 대각선의 개수를 구하시오.")).isFalse();
    }
}
