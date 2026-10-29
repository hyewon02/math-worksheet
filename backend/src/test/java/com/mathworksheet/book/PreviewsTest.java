package com.mathworksheet.book;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.mathworksheet.book.service.Previews;

class PreviewsTest {

    @Test
    void 수식_한가운데서_자르지_않고_수식_앞에서_자른다() {
        String body = "오른쪽 그림과 같이 세 점 A, B, C가 있을 때, \\(\\overleftrightarrow{\\mathrm{AB}}\\) 를 그리시오.";
        assertThat(Previews.cut(body, 30)).isEqualTo("오른쪽 그림과 같이 세 점 A, B, C가 있을 때,…");
        assertThat(Previews.cut(body, 200)).isEqualTo(body);
        assertThat(Previews.cut("짧은 문제", 80)).isEqualTo("짧은 문제");
    }
}
