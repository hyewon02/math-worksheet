package com.mathworksheet.pdf.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;

class BodyIntegrityTest {

    static final MathpixPage PAGE = new MathpixPage(1, 2000, 2600, List.of(
            new Line("l1", null, "text", "", "3 다음 그림에서 \\(\\angle x\\) 의", new Region(200, 300, 600, 40), 1, 28, 1),
            new Line("l2", null, "text", "continues_line_space", "크기를 구하시오.", new Region(200, 360, 600, 40), 1, 28, 1)));

    static ExtractedProblem problem(String body) {
        return new ExtractedProblem(null, "평가", 3, "3", 1, 100, body, new Markers(MarkerKind.NONE, 0, false), null, false,
                null, List.of(), List.of(1), 1, List.of());
    }

    @Test
    void 줄을_띄어_이은_본문과_그림_표시는_원문과_같다고_본다() {
        List<String> r = BodyIntegrity.check(List.of(problem("다음 그림에서 \\(\\angle x\\) 의 크기를 구하시오.\n[그림:p1_1]")),
                Map.of(1, PAGE));
        assertThat(r).isEmpty();
    }

    @Test
    void 글자가_하나라도_바뀌면_불일치로_알린다() {
        List<String> r = BodyIntegrity.check(List.of(problem("다음 그림에서 \\(\\angle x\\)의 크기를 구하여라.")), Map.of(1, PAGE));
        assertThat(r).singleElement().asString().startsWith("1쪽 3:");
    }
}
