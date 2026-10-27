package com.mathworksheet.pdf.inspect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.inspect.PrintedPages.Printed;
import com.mathworksheet.pdf.inspect.PrintedPages.Source;

class PrintedPagesTest {

    static Map<Integer, Integer> footers(int... pairs) {
        Map<Integer, Integer> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i], pairs[i + 1]);
        }
        return m;
    }

    @Test
    void 실제_쪽_번호가_든_쪽_레이블을_가장_먼저_쓴다() {
        List<Printed> r = PrintedPages.resolve(3, List.of("150", "151", "152"), footers(1, 9), Map.of());
        assertThat(r).extracting(Printed::number).containsExactly(150, 151, 152);
        assertThat(r).extracting(Printed::source).containsOnly(Source.LABEL);
    }

    @Test
    void 꼬리말_숫자는_이웃_쪽과_차이가_같을_때만_믿는다() {
        // 3쪽의 "3"은 본문 숫자를 잘못 집은 것(이웃은 차이 185)
        List<Printed> r = PrintedPages.resolve(5, null, footers(1, 186, 2, 187, 3, 3, 4, 189, 5, 190), Map.of());
        assertThat(r).extracting(Printed::number).containsExactly(186, 187, 188, 189, 190);
        assertThat(r.get(2).source()).isEqualTo(Source.INFERRED);
    }

    @Test
    void 번호가_인쇄되지_않은_맨_앞_쪽은_첫_번호에서_거꾸로_센다() {
        List<Printed> r = PrintedPages.resolve(6, null, footers(5, 190, 6, 191), Map.of());
        assertThat(r).extracting(Printed::number).containsExactly(186, 187, 188, 189, 190, 191);
        assertThat(r.get(0).source()).isEqualTo(Source.INFERRED_EDGE);
    }

    @Test
    void 부록처럼_번호가_건너뛰는_곳의_번호_없는_쪽은_비워_둔다() {
        List<Printed> r = PrintedPages.resolve(6, null, footers(1, 234, 2, 235, 5, 276, 6, 277), Map.of());
        assertThat(r).extracting(Printed::number).containsExactly(234, 235, null, null, 276, 277);
    }

    @Test
    void 꼬리말이_없으면_Mathpix_쪽_번호로_채운다() {
        List<Printed> r = PrintedPages.resolve(3, null, Map.of(), footers(1, 204, 2, 205));
        assertThat(r).extracting(Printed::number).containsExactly(204, 205, 206);
        assertThat(r.get(0).source()).isEqualTo(Source.MATHPIX);
    }

    @Test
    void 쪽_레이블이_1부터의_기본값이면_쓸모없다() {
        assertThat(PrintedPages.isDefault(List.of("1", "2", "3"))).isTrue();
        assertThat(PrintedPages.isDefault(List.of("150", "151"))).isFalse();
    }

    @Test
    void 꼬리말은_쪽_아래쪽의_맨_앞이나_맨_끝_숫자이고_쪽_참조는_뺀다() {
        PageText left = new PageText(1, 600, 800, List.of(
                new TextLine("3 오른쪽 그림에서", 50, 400, 200, 10),
                new TextLine("190 Ⅴ. 평면도형과 입체도형", 40, 760, 200, 10)));
        PageText right = new PageText(2, 600, 800, List.of(new TextLine("1. 평면도형의 성질 191", 380, 760, 200, 10)));
        PageText reference = new PageText(3, 600, 800, List.of(new TextLine("264쪽", 500, 740, 30, 10)));
        assertThat(PrintedPages.footerNumber(left)).isEqualTo(190);
        assertThat(PrintedPages.footerNumber(right)).isEqualTo(191);
        assertThat(PrintedPages.footerNumber(reference)).isNull();
    }
}
