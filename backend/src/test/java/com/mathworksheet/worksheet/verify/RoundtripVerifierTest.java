package com.mathworksheet.worksheet.verify;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.worksheet.LuaFilters;
import com.mathworksheet.worksheet.PandocTestSupport;
import com.mathworksheet.worksheet.pandoc.PandocRunner;

/**
 * Lua 필터가 만들 결과를 custom-style 마크다운으로 흉내 내 docx를 만들고, 원고와 비교한다.
 * 필터 구현과 상관없이 "무엇을 비교하고 무엇을 빼는가"를 고정하는 테스트다.
 */
class RoundtripVerifierTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;
    RoundtripVerifier verifier;

    static final String MANUSCRIPT = """
            ::: {.problem num="1" type="choice" space="1cm"}
            함수 \\(f(x)=\\dfrac{1}{2}x^{2}\\)의 최솟값은? \\<보기\\>

            ::: choices
            ① \\(-4\\)
            ② \\(-3\\)
            :::

            ::: answer
            ②
            :::
            :::

            ::: {.group range="2~3"}
            두 함수 \\(f(x)=2x+1\\)에 대하여 답하시오.

            ::: {.problem num="2" type="short" space="3cm"}
            \\(f(1)\\)의 값을 구하시오.
            :::

            ::: {.problem num="3" type="short" space="3cm"}
            \\(\\left(f(2)\\right)\\)의 값을 구하시오.
            :::
            :::
            """;

    /** 필터 결과 흉내: 번호·탭·<보 기> 제목·정답 줄 같은 생성물이 붙어 있다 */
    static final String RENDERED = """
            ::: {custom-style="Answer"}
            빠른 정답 1-②
            :::

            ::: {custom-style="Problem"}
            [1.]{custom-style="ProblemNumber"} 함수 \\(f(x)=\\dfrac{1}{2}x^{2}\\)의 최솟값은? \\<보기\\>
            :::

            ::: {custom-style="Choices5"}
            ① \\(-4\\) [② \\(-3\\)]{custom-style="CorrectChoice"}
            :::

            ::: {custom-style="Answer"}
            정답 ②
            :::

            ::: {custom-style="GroupStem"}
            [[2~3]]{custom-style="ProblemNumber"} 두 함수 \\(f(x)=2x+1\\)에 대하여 답하시오.
            :::

            ::: {custom-style="Problem"}
            [2.]{custom-style="ProblemNumber"} \\(f(1)\\)의 값을 구하시오.
            :::

            ::: {custom-style="Problem"}
            [3.]{custom-style="ProblemNumber"} \\(\\left(f(2)\\right)\\)의 값을 구하시오.
            :::
            """;

    @BeforeEach
    void setUp() {
        pandoc = PandocTestSupport.pandocOrSkip(dir);
        verifier = new RoundtripVerifier(pandoc, LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")).tables());
    }

    @Test
    void 생성물을_빼면_원고와_문제별로_일치한다() throws Exception {
        VerifyReport report = verify(MANUSCRIPT, RENDERED);

        assertThat(report.mismatches()).isEmpty();
        assertThat(report.units()).extracting(VerifyReport.UnitResult::key)
                .containsExactly("1", "묶음@2", "2", "3");
        assertThat(report.units().get(0).expectedMath()).isEqualTo(3);
    }

    @Test
    void 수식이_바뀐_문제만_불일치로_알려준다() throws Exception {
        VerifyReport report = verify(MANUSCRIPT, RENDERED.replace("x^{2}\\)의 최솟값", "x^{3}\\)의 최솟값"));

        assertThat(report.mismatches()).singleElement().satisfies(u -> {
            assertThat(u.key()).isEqualTo("1");
            assertThat(u.differences()).singleElement().satisfies(d -> {
                assertThat(d.expected()).isEqualTo("2");
                assertThat(d.actual()).isEqualTo("3");
            });
        });
    }

    @Test
    void 글자가_빠진_문제를_알려준다() throws Exception {
        VerifyReport report = verify(MANUSCRIPT, RENDERED.replace("두 함수", "함수"));

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key).containsExactly("묶음@2");
    }

    @Test
    void 결과에_없는_문제를_알려준다() throws Exception {
        String withoutThird = RENDERED.substring(0, RENDERED.indexOf("::: {custom-style=\"Problem\"}\n[3.]"));

        VerifyReport report = verify(MANUSCRIPT, withoutThird);

        assertThat(report.mismatches()).singleElement().satisfies(u -> {
            assertThat(u.key()).isEqualTo("3");
            assertThat(u.actual()).isNull();
        });
    }

    @Test
    void 수식_개수가_다르면_불일치다() {
        var expected = java.util.Map.of("1", new ProblemTextExtractor.Unit("⟦x⟧⟦y⟧", 2));
        var actual = java.util.Map.of("1", new ProblemTextExtractor.Unit("⟦x⟧⟦y⟧", 1));

        assertThat(RoundtripVerifier.compare("m", "d", expected, actual).allMatched()).isFalse();
    }

    static final String TABLE_MANUSCRIPT = """
            ::: {.problem num="1" type="short" space="3cm"}
            다음 표에서 빈칸에 알맞은 수를 구하시오.

            \\begin{table}
            \\captionsetup{labelformat=empty}
            \\caption{값의 표}
            \\begin{tabular}[t]{|l|l|l|}
            \\hline \\(x\\) & \\multicolumn{2}{|c|}{값} \\\\
            \\hline \\(y\\) & \\(\\dfrac{1}{2}\\) & \\\\
            \\hline
            \\end{tabular}
            \\end{table}
            :::
            """;

    static final String TABLE_RENDERED = """
            ::: {custom-style="Problem"}
            [1.]{custom-style="ProblemNumber"} 다음 표에서 빈칸에 알맞은 수를 구하시오.
            :::

            \\begin{table}
            \\captionsetup{labelformat=empty}
            \\caption{값의 표}
            \\begin{tabular}[t]{|l|l|l|}
            \\hline \\(x\\) & \\multicolumn{2}{|c|}{값} \\\\
            \\hline \\(y\\) & \\(\\dfrac{1}{2}\\) & \\\\
            \\hline
            \\end{tabular}
            \\end{table}
            """;

    @Test
    void LaTeX_표는_원고_쪽도_표_변환_필터를_거쳐_칸_글자까지_비교한다() throws Exception {
        VerifyReport report = verify(TABLE_MANUSCRIPT, TABLE_RENDERED, true);

        assertThat(report.mismatches()).isEmpty();
        assertThat(report.units().get(0).expected()).contains("값의 표", "⟦x⟧", "값", "⟦\\dfrac{1}{2}⟧");
        assertThat(report.units().get(0).expectedMath()).isEqualTo(3);
    }

    @Test
    void Word에서_표가_빠지면_불일치다() throws Exception {
        // 필터 없이 만든 docx: Pandoc이 LaTeX 표를 경고 없이 버린다. 예전에는 원고 쪽도 표를 무시해 "일치"로 나왔다.
        VerifyReport report = verify(TABLE_MANUSCRIPT, TABLE_RENDERED, false);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key).containsExactly("1");
    }

    @Test
    void 묶음_공통_지문_속_표는_공통_지문으로_비교한다() throws Exception {
        String manuscript = """
                ::: {.group range="1~2"}
                다음 표를 보고 답하시오.

                \\begin{tabular}{|c|c|}
                \\hline \\(x\\) & 1 \\\\
                \\hline
                \\end{tabular}

                ::: {.problem num="1" type="short" space="3cm"}
                첫째 물음.
                :::

                ::: {.problem num="2" type="short" space="3cm"}
                둘째 물음.
                :::
                :::
                """;
        // 결과: 공통 지문 단락(GroupStem) 다음의 표는 스타일이 없는 표 블록이다
        String rendered = """
                ::: {custom-style="GroupStem"}
                [[1~2]]{custom-style="ProblemNumber"} 다음 표를 보고 답하시오.
                :::

                \\begin{tabular}{|c|c|}
                \\hline \\(x\\) & 1 \\\\
                \\hline
                \\end{tabular}

                ::: {custom-style="Problem"}
                [1.]{custom-style="ProblemNumber"} 첫째 물음.
                :::

                ::: {custom-style="Problem"}
                [2.]{custom-style="ProblemNumber"} 둘째 물음.
                :::
                """;

        VerifyReport report = verify(manuscript, rendered, true);

        assertThat(report.mismatches()).isEmpty();
        assertThat(report.units()).extracting(VerifyReport.UnitResult::key).containsExactly("묶음@1", "1", "2");
        assertThat(report.units().get(0).actual()).contains("⟦x⟧");
    }

    @Test
    void 표_변환_뒤에도_남은_LaTeX_덩어리는_불일치로_알려준다() throws Exception {
        String manuscript = """
                ::: {.problem num="1" type="short" space="3cm"}
                다음을 구하시오.

                \\begin{center}가운데 글자\\end{center}
                :::

                ::: {.problem num="2" type="short" space="3cm"}
                넓이를 구하시오. \\newpage
                :::
                """;
        String rendered = """
                ::: {custom-style="Problem"}
                [1.]{custom-style="ProblemNumber"} 다음을 구하시오.
                :::

                ::: {custom-style="Problem"}
                [2.]{custom-style="ProblemNumber"} 넓이를 구하시오.
                :::
                """;

        VerifyReport report = verify(manuscript, rendered);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key).containsExactly("1", "2");
        assertThat(report.mismatches().get(0).differences()).singleElement().satisfies(d -> {
            assertThat(d.expected()).isEqualTo("\\begin{center}가운데 글자\\end{center}");
            assertThat(d.actual()).isEqualTo(RoundtripVerifier.LEFTOVER_LATEX);
        });
        assertThat(report.mismatches().get(1).differences())
                .anySatisfy(d -> assertThat(d.actual()).isEqualTo(RoundtripVerifier.LEFTOVER_LATEX));
    }

    private VerifyReport verify(String manuscript, String rendered) throws Exception {
        return verify(manuscript, rendered, false);
    }

    /** @param tablesFilter 결과 docx를 만들 때 표 변환 필터를 쓸지(문제지 생성과 같게) */
    private VerifyReport verify(String manuscript, String rendered, boolean tablesFilter) throws Exception {
        Path md = Files.writeString(dir.resolve("worksheet.md"), manuscript);
        Path renderedMd = Files.writeString(dir.resolve("rendered.md"), rendered);
        Path docx = dir.resolve("out.docx");
        List<String> args = new java.util.ArrayList<>(List.of("-f", "markdown+tex_math_single_backslash"));
        if (tablesFilter) {
            args.add("--lua-filter=" + LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")).tables());
        }
        args.addAll(List.of("-o", docx.toString(), renderedMd.toString()));
        pandoc.run(args, dir);
        return verifier.verify(md, docx, dir);
    }
}
