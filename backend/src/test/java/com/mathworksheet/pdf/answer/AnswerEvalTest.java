package com.mathworksheet.pdf.answer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;
import com.mathworksheet.pdf.split.SplitEval;
import com.mathworksheet.pdf.split.SplitEval.Label;

class AnswerEvalTest {

    static AnswerMatcher.Match match(int number, String answer) {
        ExtractedProblem p = new ExtractedProblem(null, "평가", number, "" + number, 3, 100, "본문",
                new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(3), 1, List.of());
        AnswerEntry e = new AnswerEntry("평가 100쪽", "평가", 100, 103, false, 0, number, "" + number, false, "원문", true, null, 1,
                List.of());
        return new AnswerMatcher.Match(p, e, null, new FinalAnswer.Result(answer,
                answer == null ? FinalAnswer.Method.NONE : FinalAnswer.Method.SHORT), List.of());
    }

    @Test
    void 표기_차이는_무시하고_뽑았는데_틀린_답을_따로_센다() {
        SplitEval labels = new SplitEval("a.pdf", false, List.of(
                new Label(3, "평가", 1, "", "\\(4 \\mathrm{~cm}\\)", null),
                new Label(3, "평가", 2, "", "50°", null),
                new Label(3, "평가", 3, "", "④", null),
                new Label(3, "평가", 4, "", "", null)));
        AnswerEval.Report r = AnswerEval.compare(labels, List.of(match(1, "4 cm"), match(2, "\\(50^{\\circ}\\)"),
                match(3, "②"), match(4, "x")));

        assertThat(r.withAnswer()).isEqualTo(3);
        assertThat(r.correct()).isEqualTo(2);
        assertThat(r.wrong()).isEqualTo(1);
        assertThat(r.wrongCases()).singleElement().asString().contains("④").contains("②");
    }
}
