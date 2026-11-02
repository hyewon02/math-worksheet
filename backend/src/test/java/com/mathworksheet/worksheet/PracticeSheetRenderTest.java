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

    /** 조립 결과와 같은 모양의 본문: 줄을 살릴 곳(하위 문항, 자료 목록, 그림 줄, 항목)과 살리지 않을 곳(글자 줄바꿈)이 섞여 있다 */
    private static final String LINES = """
            ::: {.problem num="1" type="short" space="1cm" variant="true"}
            다음 자료에 대한 도수분포표를 완성하시오.
            (단위: 회)
            34 21 42
            25 30 47
            \\begin{tabular}{|c|c|}
            \\hline 횟수 & 학생 수 \\\\
            \\hline 합계 & 20 \\\\
            \\hline
            \\end{tabular}
            (1\\) 계급의 개수는 □이다.
            (2\\) (1)에서 구한 값을 쓰시오.
            :::

            ::: {.problem num="2" type="short" space="1cm"}
            다음 그림에서 \\(x\\) 의 값을 구하시오.
            (1\\)
            ![](images/fig.png){width=4cm}
            (2\\)
            ![](images/fig.png){width=4cm}
            :::

            ::: {.problem num="3" type="short" space="1cm"}
            오른쪽 그림과 같은 삼각기
            둥에서 \\(l\\)
            일 때의 값을 말하시오.
            ㄱ. 변의 개수
            (단, 값은 자연수이다.)
            :::

            ::: {.group range="4~5"}
            다음 자료를 보시오.
            12 15

            ::: {.problem num="4" type="short" space="1cm"}
            합을 구하시오.
            :::

            ::: {.problem num="5" type="short" space="1cm"}
            차를 구하시오.
            :::
            :::
            """;

    private Path renderLines() throws Exception {
        Path md = Files.writeString(dir.resolve("lines.md"), LINES);
        Files.createDirectories(dir.resolve("images"));
        Files.copy(samples.resolve("images/difficulty-band.png"), dir.resolve("images/fig.png"));
        return render(md, false);
    }

    @Test
    void 하위_문항과_자료_목록은_Word에서_줄이_나뉜다() throws Exception {
        try (XWPFDocument doc = open(renderLines())) {
            List<String> texts = doc.getParagraphs().stream().map(XWPFParagraph::getText).toList();

            assertThat(texts).anyMatch(t -> t.contains("완성하시오.\n(단위: 회)\n34 21 42\n25 30 47"));
            // 표 뒤 하위 문항: 번호 목록이 아니라 글자 그대로, 줄마다 나뉜다. "(1)에서"는 항목 시작이 아니라 줄 안에 그대로 있다
            assertThat(texts).anyMatch(t -> t.contains("(1) 계급의 개수는 □이다.\n(2) (1)에서 구한 값을 쓰시오."));
            // 공통 지문도 같은 규칙이다(자료 목록 앞 줄이 문장으로 끝남)
            assertThat(texts).anyMatch(t -> t.contains("보시오.\n12 15"));
        }
    }

    @Test
    void 그림만_있는_줄은_그림_단락이_되어_앞뒤_글자와_붙지_않는다() throws Exception {
        try (XWPFDocument doc = open(renderLines())) {
            List<XWPFParagraph> paragraphs = doc.getParagraphs();
            int first = -1;
            for (int i = 0; i < paragraphs.size(); i++) {
                if (paragraphs.get(i).getText().contains("값을 구하시오.")) {
                    first = i;
                }
            }

            assertThat(paragraphs.get(first).getText()).endsWith("구하시오.\n(1)");
            assertThat(paragraphs.get(first + 1).getStyleID()).isEqualTo("Figure");
            assertThat(paragraphs.get(first + 2).getStyleID()).isEqualTo("Problem");
            assertThat(paragraphs.get(first + 2).getText().strip()).isEqualTo("(2)");
            assertThat(paragraphs.get(first + 3).getStyleID()).isEqualTo("Figure");
        }
    }

    @Test
    void 문장_중간의_글자_줄바꿈은_나누지_않고_항목과_단서_앞에서만_나눈다() throws Exception {
        try (XWPFDocument doc = open(renderLines())) {
            String third = doc.getParagraphs().stream().map(XWPFParagraph::getText)
                    .filter(t -> t.contains("삼각기")).findFirst().orElseThrow();

            // PDF 그림 옆 좁은 칸의 줄바꿈: Word 줄바꿈 없이 이어진다(수식으로 끝난 줄도 문장 끝이 아니다)
            assertThat(third).contains("삼각기 둥에서").contains("일 때의 값을 말하시오.\nㄱ. 변의 개수\n(단, 값은 자연수이다.)");
            assertThat(third.substring(0, third.indexOf("말하시오."))).doesNotContain("\n");
        }
    }

    @Test
    void 줄을_나눠도_역변환_비교는_모두_일치한다() throws Exception {
        Path docx = renderLines();

        assertThat(verifier.verify(dir.resolve("lines.md"), docx, dir.resolve("work"), false).mismatches()).isEmpty();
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
