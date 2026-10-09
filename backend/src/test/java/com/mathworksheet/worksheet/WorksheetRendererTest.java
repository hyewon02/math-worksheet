package com.mathworksheet.worksheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.worksheet.docx.DocxFixtures;
import com.mathworksheet.worksheet.docx.PlaceholderFiller;
import com.mathworksheet.worksheet.docx.TableKeepTogether;
import com.mathworksheet.worksheet.docx.TableKeepTogetherTest;
import com.mathworksheet.worksheet.pandoc.PandocRunner;

class WorksheetRendererTest {

    @TempDir
    Path dir;

    final Map<String, String> values = Map.of(
            "학원명", "율현수학", "시험제목", "1-2 중간고사", "날짜", "2026-10-06", "문제지번호", "WS-0042");

    @Test
    void 정답지는_answers_옵션을_켜서_pandoc을_부른다() {
        var renderer = new WorksheetRenderer(new PandocRunner("pandoc", java.time.Duration.ofSeconds(1)),
                new PlaceholderFiller(), LuaFilters.in(dir));

        var student = renderer.arguments(request(false), dir.resolve("raw.docx"));
        var answers = renderer.arguments(request(true), dir.resolve("raw.docx"));

        assertThat(student).doesNotContain("answers=true");
        assertThat(answers).containsSubsequence("-M", "answers=true");
        assertThat(answers).contains("-f", "markdown+tex_math_single_backslash");
    }

    @Test
    void 형식_설정의_보기_배치_기준을_필터에_넘긴다() throws Exception {
        Files.writeString(dir.resolve("template.json"), """
                {"name": "촘촘한 2단", "space": {"choice": "1cm"}, "choices5Max": 4, "choices3Max": 8}
                """);
        var renderer = new WorksheetRenderer(new PandocRunner("pandoc", java.time.Duration.ofSeconds(1)),
                new PlaceholderFiller(), LuaFilters.in(dir));

        var args = renderer.arguments(request(false), dir.resolve("raw.docx"));

        assertThat(args).containsSubsequence("-M", "choices5-max=4", "-M", "choices3-max=8");
    }

    @Test
    void 형식_설정이_없으면_설계서_기본값을_쓴다() {
        var renderer = new WorksheetRenderer(new PandocRunner("pandoc", java.time.Duration.ofSeconds(1)),
                new PlaceholderFiller(), LuaFilters.in(dir));

        var args = renderer.arguments(request(false), dir.resolve("raw.docx"));

        assertThat(args).contains("choices5-max=9", "choices3-max=15");
    }

    @Test
    void 표_변환_필터를_문제지_필터보다_먼저_적용한다() {
        var renderer = new WorksheetRenderer(new PandocRunner("pandoc", java.time.Duration.ofSeconds(1)),
                new PlaceholderFiller(), LuaFilters.in(dir));

        var args = renderer.arguments(request(false), dir.resolve("raw.docx"));

        assertThat(args).containsSubsequence(
                "--lua-filter=" + dir.resolve("latex-tables.lua").toAbsolutePath(),
                "--lua-filter=" + dir.resolve("worksheet.lua").toAbsolutePath());
    }

    @Test
    void 본문의_LaTeX_표가_Word_표로_나온다() throws Exception {
        PandocRunner pandoc = PandocTestSupport.pandocOrSkip(dir);
        XWPFDocument template = new XWPFDocument();
        DocxFixtures.header(template, List.of("{{학원명}} {{시험제목}} {{날짜}}"));
        DocxFixtures.footer(template, List.of("{{문제지번호}}"));
        DocxFixtures.save(template, dir.resolve("template.docx"));
        Files.writeString(dir.resolve("worksheet.md"), """
                ::: {.problem num="1" type="short" space="3cm"}
                다음 표를 보고 답하시오.

                \\begin{tabular}[t]{|l|l|l|}
                \\hline \\(x\\) & 1 & 2 \\\\
                \\hline \\(y\\) & 가 & \\\\
                \\hline
                \\end{tabular}
                :::
                """);

        var result = new WorksheetRenderer(pandoc, new PlaceholderFiller(),
                LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")))
                .render(request(false), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument out = new XWPFDocument(in)) {
            assertThat(out.getTables()).singleElement().satisfies(t -> {
                assertThat(t.getRows()).hasSize(2);
                assertThat(t.getRow(1).getCell(1).getText()).isEqualTo("가");
            });
        }
    }

    @Test
    void 묶음_공통_지문의_표가_하위_문제와_같은_단에_오도록_표_칸에_다음_단락과_함께를_건다() throws Exception {
        PandocRunner pandoc = PandocTestSupport.pandocOrSkip(dir);
        XWPFDocument template = new XWPFDocument();
        DocxFixtures.header(template, List.of("{{학원명}} {{시험제목}} {{날짜}}"));
        DocxFixtures.footer(template, List.of("{{문제지번호}}"));
        DocxFixtures.save(template, dir.resolve("template.docx"));
        Files.writeString(dir.resolve("worksheet.md"), """
                ::: {.group range="4~5"}
                두 변수 \\(x\\), \\(y\\) 사이의 관계가 다음 표와 같다.
                \\begin{tabular}[t]{|l|l|l|}
                \\hline \\(x\\) & 1 & 2 \\\\
                \\hline \\(y\\) & 3 & 6 \\\\
                \\hline
                \\end{tabular}

                ::: {.problem num="4" type="short" space="3cm"}
                \\(y\\)를 \\(x\\)에 대한 식으로 나타내시오.

                ::: answer
                \\(y=3x\\)
                :::
                :::

                ::: {.problem num="5" type="short" space="3cm"}
                \\(x=10\\)일 때 \\(y\\)의 값을 구하시오.

                ::: answer
                \\(30\\)
                :::
                :::
                :::
                """);
        var renderer = new WorksheetRenderer(pandoc, new PlaceholderFiller(),
                LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")));

        var student = renderer.render(request(false), dir.resolve("work"));
        var answers = renderer.render(request(true), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(student.output()); XWPFDocument out = new XWPFDocument(in)) {
            assertThat(out.getTables()).singleElement().satisfies(t ->
                    assertThat(TableKeepTogetherTest.cellParagraphs(t)).allSatisfy(p ->
                            assertThat(TableKeepTogetherTest.keepNext(p)).isTrue()));
        }
        try (InputStream in = Files.newInputStream(answers.output()); XWPFDocument out = new XWPFDocument(in)) {
            assertThat(out.getTables()).hasSize(2);
            assertThat(out.getTables()).filteredOn(t -> TableKeepTogether.ANSWER_TABLE_STYLE.equals(t.getStyleID()))
                    .singleElement().satisfies(t -> assertThat(TableKeepTogetherTest.cellParagraphs(t))
                            .noneSatisfy(p -> assertThat(TableKeepTogetherTest.keepNext(p)).isTrue()));
        }
    }

    @Test
    void 형식_파일의_머리말을_가져오고_빈칸을_채운다() throws Exception {
        PandocRunner pandoc = PandocTestSupport.pandocOrSkip(dir);
        XWPFDocument template = new XWPFDocument();
        DocxFixtures.header(template, List.of("{{학원명}} {{시험제목}} {{날짜}}"));
        DocxFixtures.footer(template, List.of("{{문제지번호}}"));
        DocxFixtures.save(template, dir.resolve("template.docx"));
        Files.writeString(dir.resolve("worksheet.md"), "함수 \\(f(x)=x^{2}\\)의 최솟값은?");
        Files.writeString(dir.resolve(LuaFilters.TABLES_FILE), "return {}");
        Files.writeString(dir.resolve(LuaFilters.WORKSHEET_FILE), "return {}");

        var result = new WorksheetRenderer(pandoc, new PlaceholderFiller(), LuaFilters.in(dir))
                .render(request(false), dir.resolve("work"));

        assertThat(result.leftovers()).isEmpty();
        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument out = new XWPFDocument(in)) {
            assertThat(out.getHeaderList()).anySatisfy(h -> assertThat(h.getText()).contains("율현수학 1-2 중간고사 2026-10-06"));
            assertThat(out.getFooterList()).anySatisfy(f -> assertThat(f.getText()).contains("WS-0042"));
            assertThat(out.getParagraphs()).anySatisfy(p -> assertThat(p.getText()).contains("최솟값은?"));
        }
        try (var leftovers = Files.list(dir.resolve("work"))) {
            assertThat(leftovers).as("작업 폴더에 중간 파일을 남기지 않는다").isEmpty();
        }
    }

    private WorksheetRenderer.Request request(boolean answers) {
        return new WorksheetRenderer.Request(dir.resolve("worksheet.md"), dir, dir.resolve("template.docx"),
                answers, values, dir.resolve("out").resolve(answers ? "answers.docx" : "student.docx"));
    }
}
