package com.mathworksheet.worksheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.worksheet.docx.DocxFixtures;
import com.mathworksheet.worksheet.docx.PlaceholderFiller;
import com.mathworksheet.worksheet.pandoc.PandocRunner;
import com.mathworksheet.worksheet.verify.RoundtripVerifier;
import com.mathworksheet.worksheet.verify.VerifyReport;

/** 오른쪽 그림(설계서 8장): 원고의 {@code .side} 그림이 테두리 없는 2칸 표가 되고 역변환 비교를 통과하는지 pandoc을 실제로 돌려 확인한다 */
class SideFigureRenderTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;
    WorksheetRenderer renderer;

    static final String MANUSCRIPT = """
            ::: {.problem num="1" type="choice" space="1cm"}
            오른쪽 그림에서 \\(x\\)의 값은?
            (단, 답은 자연수이다.)
            ![](images/side.png){width=3.2cm .side}

            ::: choices
            ① \\(1\\)
            ② \\(2\\)
            :::

            ::: answer
            ②
            :::
            :::

            ::: {.problem num="2" type="short" space="1cm"}
            \\(1+1\\)의 값을 구하시오.

            ::: answer
            \\(2\\)
            :::
            :::
            """;

    @BeforeEach
    void setUp() throws Exception {
        pandoc = PandocTestSupport.pandocOrSkip(dir);
        XWPFDocument template = new XWPFDocument();
        DocxFixtures.header(template, List.of("{{학원명}} {{시험제목}} {{날짜}}"));
        DocxFixtures.footer(template, List.of("{{문제지번호}}"));
        DocxFixtures.save(template, dir.resolve("template.docx"));
        Files.createDirectories(dir.resolve("images"));
        ImageIO.write(new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB), "png", dir.resolve("images/side.png").toFile());
        Files.writeString(dir.resolve("worksheet.md"), MANUSCRIPT);
        renderer = new WorksheetRenderer(pandoc, new PlaceholderFiller(),
                LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")));
    }

    @Test
    void 글은_왼쪽_칸_그림은_오른쪽_칸에_들어가고_보기는_표_아래에_남는다() throws Exception {
        var result = renderer.render(request(false), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument doc = new XWPFDocument(in)) {
            XWPFTable table = doc.getTables().getFirst();
            assertThat(table.getNumberOfRows()).isEqualTo(1);
            assertThat(table.getRow(0).getCell(0).getText()).contains("오른쪽 그림에서").contains("답은 자연수");
            assertThat(table.getRow(0).getCell(1).getParagraphs().getFirst().getStyleID()).isEqualTo("Figure");
            assertThat(table.getRow(0).getCell(1).getParagraphs().getFirst().getRuns())
                    .anySatisfy(r -> assertThat(r.getEmbeddedPictures()).isNotEmpty());
            assertThat(doc.getParagraphs()).filteredOn(p -> p.getStyleID() != null && p.getStyleID().startsWith("Choices"))
                    .singleElement().satisfies(p -> assertThat(p.getText()).contains("①"));
        }
    }

    @Test
    void 형식_파일의_표_테두리를_덮어쓰도록_테두리_없음을_직접_적는다() throws Exception {
        var result = renderer.render(request(false), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument doc = new XWPFDocument(in)) {
            XWPFTable table = doc.getTables().getFirst();
            assertThat(table.getTopBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
            assertThat(table.getBottomBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
            assertThat(table.getLeftBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
            assertThat(table.getRightBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
            assertThat(table.getInsideHBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
            assertThat(table.getInsideVBorderType()).isEqualTo(XWPFTable.XWPFBorderType.NONE);
        }
    }

    @Test
    void 표_안의_번호를_찾아_학생용과_정답지_모두_역변환_비교를_통과한다() {
        var verifier = new RoundtripVerifier(pandoc,
                PandocTestSupport.worksheetDir().resolve("filters").resolve(LuaFilters.TABLES_FILE));

        for (boolean answers : new boolean[] {false, true}) {
            var result = renderer.render(request(answers), dir.resolve("work"));
            VerifyReport report = verifier.verify(dir.resolve("worksheet.md"), result.output(), dir.resolve("work"));

            assertThat(report.units()).extracting(VerifyReport.UnitResult::key).containsExactly("1", "2");
            assertThat(report.mismatches()).as(answers ? "정답지" : "학생용").isEmpty();
        }
    }

    private WorksheetRenderer.Request request(boolean answers) {
        return new WorksheetRenderer.Request(dir.resolve("worksheet.md"), dir, dir.resolve("template.docx"), answers,
                Map.of("학원명", "율현수학", "시험제목", "오른쪽 그림", "날짜", "2026-11-05", "문제지번호", "WS-0001"),
                dir.resolve("out").resolve(answers ? "answers.docx" : "student.docx"));
    }
}
