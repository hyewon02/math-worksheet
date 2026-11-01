package com.mathworksheet.worksheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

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
 * 유형 연습지(v2 5단계, sample-04.md): 회차 제목(SectionTitle)·유형 이름(TypeLabel)이 학생용·정답지 모두에 나오고,
 * 회차마다 번호가 1부터 다시 시작하며, 역변환 비교가 회차 제목·유형 이름의 위치를 검사하는지 pandoc을 실제로 돌려 확인한다.
 */
class PracticeSheetRenderTest {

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
    void 회차_제목과_유형_이름이_나오고_번호가_회차마다_1부터_다시_시작한다() throws Exception {
        for (boolean answers : new boolean[] {false, true}) {
            Path docx = render(samples.resolve("sample-04.md"), answers);
            try (XWPFDocument doc = open(docx)) {
                List<XWPFParagraph> ps = doc.getParagraphs();
                assertThat(ps.stream().filter(p -> "SectionTitle".equals(p.getStyleID())).map(XWPFParagraph::getText))
                        .containsExactly("유사문제 1회", "유사문제 2회");
                assertThat(ps.stream().filter(p -> "TypeLabel".equals(p.getStyleID())).map(XWPFParagraph::getText))
                        .containsExactly("도수의 총합이 주어질 때, 도수 구하기", "백분율 구하기",
                                "도수의 총합이 주어질 때, 도수 구하기", "도수분포표 읽기");
                // 유형 이름 바로 다음 단락이 문제 번호 줄(묶음 첫 문제면 공통 지문)
                for (int i = 0; i < ps.size(); i++) {
                    if ("TypeLabel".equals(ps.get(i).getStyleID())) {
                        assertThat(ps.get(i + 1).getStyleID()).isIn("Problem", "GroupStem");
                    }
                }
                List<String> numbers = ps.stream().filter(p -> "Problem".equals(p.getStyleID()))
                        .map(p -> p.getText().split("\t")[0]).filter(s -> s.matches("\\d+\\.")).toList();
                assertThat(numbers).containsExactly("1.", "2.", "3.", "4.", "1.", "2.", "3.", "4.");
                assertThat(ps.stream().filter(p -> "GroupStem".equals(p.getStyleID())).findFirst().orElseThrow().getText())
                        .startsWith("[2~3]");
                if (answers) {
                    // 빠른 정답표는 회차마다 따로
                    assertThat(doc.getTables()).extracting(XWPFTable::getStyleID)
                            .startsWith("DifficultyTable", "AnswerTable", "AnswerTable");
                    assertThat(ps).anySatisfy(p -> assertThat(p.getText()).isEqualTo("정답 ③"));
                }
            }
        }
    }

    @Test
    void 역변환_비교가_회차_키로_모두_일치한다() throws Exception {
        for (boolean answers : new boolean[] {false, true}) {
            Path docx = render(samples.resolve("sample-04.md"), answers);
            VerifyReport report = verifier.verify(samples.resolve("sample-04.md"), docx, dir.resolve("work"), answers);

            assertThat(report.mismatches()).as(answers ? "정답지" : "학생용").isEmpty();
            assertThat(report.units()).extracting(VerifyReport.UnitResult::key).containsExactly(
                    ProblemTextExtractor.DIFFICULTY_KEY, "회차1 제목", "회차1/1", "회차1/2", "회차1/3", "회차1/4",
                    "회차2 제목", "회차2/1", "묶음@회차2/2", "회차2/2", "회차2/3", "회차2/4");
        }
    }

    @Test
    void 유형_이름이나_회차_제목이_결과에서_빠지면_불일치다() throws Exception {
        String manuscript = Files.readString(samples.resolve("sample-04.md"));
        // 원고에서 둘째 회차 제목과 첫 유형 이름을 뺀 것으로 docx를 만들고, 원래 원고와 비교한다
        String broken = manuscript.replace("::: section\n유사문제 2회\n:::\n\n", "")
                .replace("::: section\r\n유사문제 2회\r\n:::\r\n\r\n", "")
                .replaceFirst("::: typelabel\r?\n백분율 구하기\r?\n:::\r?\n\r?\n", "");
        assertThat(broken).isNotEqualTo(manuscript);
        Path brokenMd = Files.writeString(dir.resolve("broken.md"), broken);
        Files.createDirectories(dir.resolve("images"));
        Files.copy(samples.resolve("images/difficulty-band.png"), dir.resolve("images/difficulty-band.png"));
        Path docx = render(brokenMd, false);

        VerifyReport report = verifier.verify(samples.resolve("sample-04.md"), docx, dir.resolve("work"), false);

        assertThat(report.mismatches()).extracting(VerifyReport.UnitResult::key)
                .contains("회차1/3", "회차2 제목", "회차2/1");
    }

    private Path render(Path manuscript, boolean answers) {
        Path out = dir.resolve("out").resolve(manuscript.getFileName() + (answers ? "-answers" : "-student") + ".docx");
        renderer.render(new WorksheetRenderer.Request(manuscript, manuscript.getParent(), template, answers,
                Map.of("학원명", "율현수학", "시험제목", "유형 연습", "날짜", "2026-11-01", "문제지번호", "WS-0004"), out),
                dir.resolve("work"));
        return out;
    }

    private static XWPFDocument open(Path docx) throws Exception {
        try (InputStream in = Files.newInputStream(docx)) {
            return new XWPFDocument(in);
        }
    }
}
