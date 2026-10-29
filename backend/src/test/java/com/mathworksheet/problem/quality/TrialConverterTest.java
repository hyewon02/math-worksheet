package com.mathworksheet.problem.quality;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.worksheet.LuaFilters;
import com.mathworksheet.worksheet.PandocTestSupport;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;

class TrialConverterTest {

    @TempDir
    Path dir;

    TrialConverter converter() {
        var pandoc = PandocTestSupport.pandocOrSkip(dir);
        var paths = new AppPaths(new AppProperties(dir, null, null, "학원", null, null, null));
        return new TrialConverter(pandoc, paths, LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")));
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
    void OCR이_준_LaTeX_표는_Word_표로_바뀌어_통과한다() {
        String body = "다음 표를 보시오.\n\n\\begin{tabular}[t]{|l|l|}\n\\hline \\(x\\) & 1 \\\\\n\\hline \\(y\\) & 2 \\\\\n\\hline\n\\end{tabular}";
        assertThat(converter().convert(problem(body)).ok()).isTrue();
    }

    @Test
    void Word에서_경고_없이_사라지는_LaTeX_덩어리를_찾아낸다() {
        // 표가 아닌 LaTeX 환경은 표 변환 필터가 두고, Pandoc은 Word에서 말없이 버린다
        TrialConverter.Result r = converter().convert(problem("값은?\n\n\\begin{center}\n가운데 글\n\\end{center}"));

        assertThat(r.ok()).isFalse();
        assertThat(r.failedMath()).anySatisfy(s -> assertThat(s).contains("\\begin{center}"));
    }

    @Test
    void 경고_문장에서_수식만_뽑는다() {
        String stderr = "[WARNING] Could not convert TeX math \\left( x, rendering as TeX:\n  \\left( x\n";
        assertThat(TrialConverter.failedMath(stderr)).containsExactly("\\left( x");
    }
}
