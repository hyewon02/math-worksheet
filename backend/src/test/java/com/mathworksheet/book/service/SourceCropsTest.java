package com.mathworksheet.book.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;

class SourceCropsTest {

    private static Line line(String type, String text, int x, int y, int w, int h) {
        return new Line("l" + y, null, type, null, text, new Region(x, y, w, h), null, null, 1.0);
    }

    @Test
    void 본문에_쓰인_줄과_그_옆_그림을_감싼다() {
        MathpixPage page = new MathpixPage(1, 2000, 2800, List.of(
                line("text", "1 다음 그림에서 x의 값을 구하시오.", 100, 100, 700, 40),
                line("diagram", null, 820, 90, 300, 260),
                line("text", "2 다른 문제의 본문입니다.", 100, 500, 700, 40)));

        Region r = SourceCrops.area(page, "다음 그림에서 x의 값을 구하시오.\n[그림:a]\n1 다음 그림에서 x의 값을 구하시오.");

        assertThat(r).isEqualTo(new Region(100, 90, 1020, 260));
    }

    @Test
    void 짧은_줄만_맞으면_위치를_모른다고_본다() {
        MathpixPage page = new MathpixPage(1, 2000, 2800, List.of(line("text", "그림", 100, 100, 80, 40)));

        assertThat(SourceCrops.area(page, "그림")).isNull();
    }
}
