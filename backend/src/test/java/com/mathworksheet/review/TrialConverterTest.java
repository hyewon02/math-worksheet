package com.mathworksheet.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.worksheet.PandocTestSupport;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;

class TrialConverterTest {

    @TempDir
    Path dir;

    TrialConverter converter() {
        var pandoc = PandocTestSupport.pandocOrSkip(dir);
        var paths = new AppPaths(new AppProperties(dir, null, null, "학원", null));
        return new TrialConverter(pandoc, paths);
    }

    static ProblemSnapshot problem(String body) {
        return new ProblemSnapshot(1L, 0, ProblemType.SHORT, body, List.of(), null, AnswerStatus.LATER, "", List.of(), null);
    }

    @Test
    void Word_수식으로_바뀌는_문제는_통과한다() {
        assertThat(converter().convert(problem("함수 \\(f(x)=\\frac{1}{2}x^{2}\\)의 값은?")).ok()).isTrue();
    }

    @Test
    void Word_수식으로_바꿀_수_없는_수식을_찾아낸다() {
        TrialConverter.Result r = converter().convert(problem("값은 \\(\\frac{1}{2\\)이고 \\(x^{2}\\)이다."));

        assertThat(r.ok()).isFalse();
        assertThat(r.failedMath()).containsExactly("\\frac{1}{2");
    }

    @Test
    void 경고_문장에서_수식만_뽑는다() {
        String stderr = "[WARNING] Could not convert TeX math \\left( x, rendering as TeX:\n  \\left( x\n";
        assertThat(TrialConverter.failedMath(stderr)).containsExactly("\\left( x");
    }
}
