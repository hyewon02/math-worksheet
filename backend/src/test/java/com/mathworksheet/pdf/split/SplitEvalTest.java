package com.mathworksheet.pdf.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;
import com.mathworksheet.pdf.split.SplitEval.Label;

class SplitEvalTest {

    static ExtractedProblem problem(int page, String section, int number, String body) {
        return new ExtractedProblem(null, section, number, "" + number, page, null, body,
                new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(page), 1, List.of());
    }

    @Test
    void 구역_번호_쪽이_같고_본문이_라벨_첫머리로_시작하면_맞음이다() {
        SplitEval labels = new SplitEval("a.pdf", false, List.of(
                new Label(3, "기초 문제", 1, "다음 그림에서", null, null),
                new Label(3, "기초 문제", 2, "정십이각형", null, null),
                new Label(4, "기본 문제", 3, "", null, null)));
        SplitEval.Report r = labels.compare(List.of(
                problem(3, "기초  문제", 1, "다음 그림 에서 x를 구하시오."),
                problem(3, "기초 문제", 2, "엉뚱한 본문"),
                problem(5, "기본 문제", 9, "남는 문제")));

        assertThat(r.found()).isEqualTo(2);
        assertThat(r.exact()).isEqualTo(1);
        assertThat(r.startMismatch()).isEqualTo(1);
        assertThat(r.missing()).containsExactly("4쪽 기본 문제 3");
        assertThat(r.extra()).hasSize(1);
        assertThat(r.recall()).isEqualTo(2.0 / 3);
    }
}
