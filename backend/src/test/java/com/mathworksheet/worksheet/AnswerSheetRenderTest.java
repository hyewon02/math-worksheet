package com.mathworksheet.worksheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.worksheet.docx.PlaceholderFiller;
import com.mathworksheet.worksheet.pandoc.PandocRunner;
import com.mathworksheet.worksheet.verify.ProblemTextExtractor;
import com.mathworksheet.worksheet.verify.RoundtripVerifier;
import com.mathworksheet.worksheet.verify.VerifyReport;

/**
 * v2 답지 서식(설계서 8장): 난이도 정리(띠 그래프 + 난이도 표), 해설·채점 기준, 변형 표시가 학생용·정답지에 맞게 나오고
 * 역변환 비교가 본문·보기·정답만 글자로 비교하며 해설·채점 기준·난이도 정리는 "나왔는지"만 보는지 pandoc을 실제로 돌려 확인한다.
 * 기준 원고는 worksheet/samples/sample-03.md, 형식은 내장 형식(naesin-2col.docx).
 */
class AnswerSheetRenderTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;
    WorksheetRenderer renderer;
    RoundtripVerifier verifier;
    Path samples;
    Path template;

    @BeforeEach
    void setUp() {
        pandoc = PandocTestSupport.pandocOrSkip(dir);
        Path filters = PandocTestSupport.worksheetDir().resolve("filters");
        renderer = new WorksheetRenderer(pandoc, new PlaceholderFiller(), LuaFilters.in(filters));
        verifier = new RoundtripVerifier(pandoc, LuaFilters.in(filters).tables());
        samples = PandocTestSupport.worksheetDir().resolve("samples");
        template = PandocTestSupport.worksheetDir().resolve("templates/naesin-2col.docx");
    }

    @Test
    void 학생용에는_해설과_채점_기준이_없고_첫_문제_앞에_띠_그래프와_난이도_표가_있다() throws Exception {
        Path student = render("sample-03", false);

        try (XWPFDocument doc = open(student)) {
            assertThat(doc.getParagraphs()).noneSatisfy(p -> assertThat(p.getStyleID()).isEqualTo("Explanation"));
            assertThat(doc.getTables()).extracting(XWPFTable::getStyleID).containsExactly("DifficultyTable");
            assertDifficultyFirst(doc);
            assertThat(text(doc)).doesNotContain("변형").doesNotContain("해설");
            // 2번 본문의 빈 줄 뒤 "(1) …" 단락: 번호 목록(자동 번호)이 아니라 "(1)" 글자 그대로 문제 단락에 나온다
            XWPFParagraph sub = doc.getParagraphs().get(indexOf(doc.getParagraphs(), "한 봉지에"));
            assertThat(sub.getStyleID()).isEqualTo("Problem");
            assertThat(sub.getText()).startsWith("\t(1) 한 봉지에").contains("구하시오.\n(2) (1)에서");
            assertThat(sub.getNumID()).isNull();
        }
    }

    @Test
    void 정답지에는_정답_줄_아래_해설과_채점_기준_표가_나오고_변형_문제_번호_옆에만_변형이_붙는다() throws Exception {
        Path answers = render("sample-03", true);

        try (XWPFDocument doc = open(answers)) {
            assertDifficultyFirst(doc);
            assertThat(doc.getTables()).extracting(XWPFTable::getStyleID)
                    .containsExactly("DifficultyTable", "AnswerTable", "Rubric", "Rubric");
            List<XWPFParagraph> paragraphs = doc.getParagraphs();
            int answerOf1 = indexOf(paragraphs, "정답 ③");
            assertThat(paragraphs.get(answerOf1 + 1).getStyleID()).isEqualTo("Explanation");
            assertThat(paragraphs.get(answerOf1 + 1).getText()).startsWith("해설 ");

            // 하위 문항 정답은 "(1)" 글자가 그대로 남고 정답 줄 안에서 줄을 바꾼다
            XWPFParagraph sub = paragraphs.get(indexOf(paragraphs, "정답 (1) 27개"));
            assertThat(sub.getStyleID()).isEqualTo("Answer");
            assertThat(sub.getText()).contains("(1) 27개").contains("(2) 35개");

            // 채점 기준: 정답지 단위(%, 점) 그대로 배점 칸에
            XWPFTable rubric = doc.getTables().get(2);
            assertThat(rubric.getRow(0).getCell(0).getText()).isEqualTo("채점 기준");
            assertThat(rubric.getRow(3).getCell(1).getText()).isEqualTo("40%");
            assertThat(doc.getTables().get(3).getRow(1).getCell(1).getText()).isEqualTo("3점");

            // 변형 표시: 3번·6번(변형)만
            assertThat(paragraphs).filteredOn(p -> p.getText().contains("변형"))
                    .extracting(p -> p.getText().substring(0, 2)).containsExactly("3.", "6.");
        }
    }

    @Test
    void 학생용과_정답지_모두_역변환_비교를_통과하고_정답지는_정답까지_비교한다() throws Exception {
        for (boolean answers : new boolean[] {false, true}) {
            Path docx = render("sample-03", answers);
            VerifyReport report = verifier.verify(samples.resolve("sample-03.md"), docx, dir.resolve("work"), answers);

            assertThat(report.units()).extracting(VerifyReport.UnitResult::key).containsExactly(
                    ProblemTextExtractor.DIFFICULTY_KEY, "1", "2", "3", "4", "5", "6", "묶음@7", "7", "8");
            assertThat(report.mismatches()).as(answers ? "정답지" : "학생용").isEmpty();
            VerifyReport.UnitResult second = report.units().get(2);
            if (answers) {
                assertThat(second.expected()).endsWith("(1) 27개 (2) 35개");
            } else {
                assertThat(second.expected()).doesNotContain("27개");
            }
        }
    }

    @Test
    void 정답지를_학생용으로_비교하면_정답과_해설_채점_기준이_나와서_불일치다() throws Exception {
        Path answers = render("sample-03", true);

        VerifyReport report = verifier.verify(samples.resolve("sample-03.md"), answers, dir.resolve("work"), false);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key)
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
        VerifyReport.UnitResult fourth = report.mismatches().get(3);
        assertThat(fourth.differences()).extracting(VerifyReport.Difference::actual)
                .contains("(해설)", "(채점 기준)");
        assertThat(fourth.actualMath()).as("학생용에 나오면 안 되는 정답 수식도 센다").isGreaterThan(fourth.expectedMath());
    }

    @Test
    void 학생용을_정답지로_비교하면_정답과_해설이_없어_불일치다() throws Exception {
        Path student = render("sample-03", false);

        VerifyReport report = verifier.verify(samples.resolve("sample-03.md"), student, dir.resolve("work"), true);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key)
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
        assertThat(report.mismatches().getFirst().differences()).extracting(VerifyReport.Difference::expected)
                .contains("③", "(해설)");
    }

    @Test
    void 정답지에서_정답_글자가_바뀌면_불일치로_알려준다() throws Exception {
        String changed = Files.readString(samples.resolve("sample-03.md")).replace("(2\\) 35개", "(2\\) 36개");
        Path md = Files.writeString(dir.resolve("changed.md"), changed);
        Path answers = render("sample-03", true);

        VerifyReport report = verifier.verify(md, answers, dir.resolve("work"), true);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key).containsExactly("2");
    }

    @Test
    void 수식_표시_없이_저장된_정답도_정답지에서_수식으로_나오고_역변환_비교를_통과한다() throws Exception {
        // 실제 책에서 뽑힌 정답 모양(수식 표시 없이 LaTeX만)과 \mathrm·~·\triangle이 든 본문(10-31 인쇄 확인에서 발견)
        var snapshots = List.of(
                new com.mathworksheet.worksheet.domain.ProblemSnapshot(1L, 0, com.mathworksheet.problem.domain.ProblemType.SHORT,
                        "\\(\\triangle \\mathrm{ABC}\\)에서 \\(\\angle x\\)의 크기를 구하시오.", List.of(), "\\angle x=36^{\\circ}",
                        com.mathworksheet.problem.domain.AnswerStatus.ENTERED, "", List.of(), null),
                new com.mathworksheet.worksheet.domain.ProblemSnapshot(2L, 0, com.mathworksheet.problem.domain.ProblemType.SHORT,
                        "부피를 구하시오.", List.of(), "(1) 84 \\pi\\left(\\mathrm{~cm}^{3}\\right)\n(2) 20 \\text { (개) }",
                        com.mathworksheet.problem.domain.AnswerStatus.ENTERED, "", List.of(), null));
        var layout = new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Layout(
                t -> new java.math.BigDecimal("3"), new java.math.BigDecimal("8.2"));
        String markdown = new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler().assemble(snapshots.stream()
                .map(s -> new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Item(s,
                        com.mathworksheet.worksheet.domain.SpaceSize.NORMAL)).toList(), layout).markdown();
        Path md = Files.writeString(dir.resolve("raw-answers.md"), markdown);
        Path out = dir.resolve("out/raw-answers.docx");
        renderer.render(new WorksheetRenderer.Request(md, dir, template, true,
                Map.of("학원명", "율현수학", "시험제목", "정답 수식", "날짜", "2026-10-31", "문제지번호", "WS-0004"), out), dir.resolve("work"));

        VerifyReport report = verifier.verify(md, out, dir.resolve("work"), true);
        assertThat(report.mismatches()).isEmpty();
        try (XWPFDocument doc = open(out)) {
            List<XWPFParagraph> answers = doc.getParagraphs().stream().filter(p -> "Answer".equals(p.getStyleID())).toList();
            assertThat(answers).hasSize(3);   // 빠른 정답표 제목 + 정답 줄 2개
            for (XWPFParagraph a : answers.subList(1, 3)) {
                assertThat(a.getCTP().xmlText()).as("정답이 Word 수식(OMML)으로 들어간다").contains("oMath");
                assertThat(a.getText()).doesNotContain("^{").doesNotContain("\\");
            }
        }
    }

    @Test
    void 줄_수식이_든_두_줄_정답과_호가_든_본문도_역변환_비교를_통과하고_정답이_바뀌면_알아챈다() throws Exception {
        // 실제 책(출판사 C) 정답: 둘째 줄이 줄 수식이라 Word에서 Answer 단락이 둘로 나뉜다(11-01 발견). 본문에는 호 \overparen
        String answer = "\\(\\angle x=\\angle \\mathrm{ABC}\\) (또는 \\(\\angle \\mathrm{CBA}\\) )\n"
                + "\\[\\angle y=\\angle \\mathrm{BCA} \\text { (또는 } \\angle \\mathrm{ACB} \\text { ) }\\]";
        Path md = assembleOne("\\(\\overparen{\\mathrm{AB}}=4 \\mathrm{~cm}\\)일 때 각의 크기를 구하시오.", answer, "two-line.md");
        Path out = dir.resolve("out/two-line.docx");
        renderer.render(new WorksheetRenderer.Request(md, dir, template, true,
                Map.of("학원명", "율현수학", "시험제목", "두 줄 정답", "날짜", "2026-11-01", "문제지번호", "WS-0005"), out), dir.resolve("work"));

        assertThat(verifier.verify(md, out, dir.resolve("work"), true).mismatches()).isEmpty();

        // 둘째 줄을 바꾼 원고와 비교하면 불일치(둘째 단락도 비교한다)
        Path changed = Files.writeString(dir.resolve("two-line-changed.md"), Files.readString(md).replace("\\mathrm{BCA}", "\\mathrm{BAC}"));
        assertThat(verifier.verify(changed, out, dir.resolve("work"), true).mismatches()).hasSize(1);
    }

    private Path assembleOne(String body, String answer, String name) throws Exception {
        var snapshot = new com.mathworksheet.worksheet.domain.ProblemSnapshot(1L, 0, com.mathworksheet.problem.domain.ProblemType.SHORT,
                body, List.of(), answer, com.mathworksheet.problem.domain.AnswerStatus.ENTERED, "", List.of(), null);
        var layout = new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Layout(
                t -> new java.math.BigDecimal("3"), new java.math.BigDecimal("8.2"));
        String markdown = new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler().assemble(List.of(
                new com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Item(snapshot,
                        com.mathworksheet.worksheet.domain.SpaceSize.NORMAL)), layout).markdown();
        return Files.writeString(dir.resolve(name), markdown);
    }

    @Test
    void 난이도가_없는_sample_01은_난이도_정리_없이_예전과_같이_나오고_역변환_비교를_통과한다() throws Exception {
        for (boolean answers : new boolean[] {false, true}) {
            Path docx = render("sample-01", answers);
            VerifyReport report = verifier.verify(samples.resolve("sample-01.md"), docx, dir.resolve("work"), answers);

            assertThat(report.units()).hasSize(13);
            assertThat(report.units()).extracting(VerifyReport.UnitResult::key).doesNotContain(ProblemTextExtractor.DIFFICULTY_KEY);
            assertThat(report.mismatches()).as(answers ? "정답지" : "학생용").isEmpty();
            try (XWPFDocument doc = open(docx)) {
                assertThat(doc.getTables()).extracting(XWPFTable::getStyleID).doesNotContain("DifficultyTable", "Rubric");
                assertThat(doc.getParagraphs()).noneSatisfy(p -> assertThat(p.getStyleID()).isEqualTo("Explanation"));
            }
        }
    }

    // ---------- 도우미 ----------

    /** 본문 첫 요소가 띠 그래프 그림(Figure) 단락, 다음이 난이도 표 */
    private static void assertDifficultyFirst(XWPFDocument doc) {
        List<IBodyElement> body = doc.getBodyElements();
        assertThat(body.get(0)).isInstanceOfSatisfying(XWPFParagraph.class, p -> {
            assertThat(p.getStyleID()).isEqualTo("Figure");
            assertThat(p.getRuns()).anySatisfy(r -> assertThat(r.getEmbeddedPictures()).isNotEmpty());
        });
        assertThat(body.get(1)).isInstanceOfSatisfying(XWPFTable.class, t -> {
            assertThat(t.getStyleID()).isEqualTo("DifficultyTable");
            assertThat(t.getRow(0).getCell(0).getText()).isEqualTo("번호");
            assertThat(t.getRow(1).getCell(0).getText()).isEqualTo("난이도");
            assertThat(t.getRow(1).getCell(1).getText()).isEqualTo("하");
            assertThat(t.getRow(1).getCell(5).getText()).as("5번은 난이도가 없어 중").isEqualTo("중");
        });
    }

    private Path render(String sample, boolean answers) {
        Path out = dir.resolve("out").resolve(sample + (answers ? "-answers" : "-student") + ".docx");
        renderer.render(new WorksheetRenderer.Request(samples.resolve(sample + ".md"), samples, template, answers,
                Map.of("학원명", "율현수학", "시험제목", "답지 서식", "날짜", "2026-10-29", "문제지번호", "WS-0003"), out),
                dir.resolve("work"));
        return out;
    }

    private static XWPFDocument open(Path docx) throws Exception {
        try (InputStream in = Files.newInputStream(docx)) {
            return new XWPFDocument(in);
        }
    }

    private static String text(XWPFDocument doc) {
        StringBuilder s = new StringBuilder();
        doc.getParagraphs().forEach(p -> s.append(p.getText()).append('\n'));
        return s.toString();
    }

    private static int indexOf(List<XWPFParagraph> paragraphs, String text) {
        for (int i = 0; i < paragraphs.size(); i++) {
            if (paragraphs.get(i).getText().contains(text)) {
                return i;
            }
        }
        throw new AssertionError("단락을 찾을 수 없음: " + text);
    }
}
