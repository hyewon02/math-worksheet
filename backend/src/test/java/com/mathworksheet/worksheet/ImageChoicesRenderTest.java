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
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.worksheet.docx.DocxFixtures;
import com.mathworksheet.worksheet.docx.PlaceholderFiller;
import com.mathworksheet.worksheet.pandoc.PandocRunner;
import com.mathworksheet.worksheet.verify.RoundtripVerifier;
import com.mathworksheet.worksheet.verify.VerifyReport;

/**
 * 그림형 보기(설계서 9장 "그래프형 보기"): 원고의 {@code ::: {.choices .image}} 구역이 Word에서 보기 배치 없이
 * Figure 그림 단락 하나로 나오고, 역변환 비교를 통과하는지 pandoc을 실제로 돌려 확인한다.
 */
class ImageChoicesRenderTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;
    WorksheetRenderer renderer;

    static final String MANUSCRIPT = """
            ::: {.problem num="1" type="choice" space="1cm"}
            다음 중 일차함수 \\(y=2x+1\\)의 그래프는?

            ::: {.choices .image}
            ![](images/choices.png){width=6.6cm}
            :::

            ::: answer
            ②
            :::
            :::

            ::: {.problem num="2" type="choice" space="1cm"}
            \\(1+1\\)의 값은?

            ::: choices
            ① \\(1\\)
            ② \\(2\\)
            :::

            ::: answer
            ②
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
        ImageIO.write(new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB), "png", dir.resolve("images/choices.png").toFile());
        Files.writeString(dir.resolve("worksheet.md"), MANUSCRIPT);
        renderer = new WorksheetRenderer(pandoc, new PlaceholderFiller(),
                LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")));
    }

    @Test
    void 그림형_보기는_보기_배치_없이_문제_바로_아래_Figure_그림_단락_하나로_나온다() throws Exception {
        var result = renderer.render(request(false), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument doc = new XWPFDocument(in)) {
            List<XWPFParagraph> paragraphs = doc.getParagraphs();
            int question = indexOf(paragraphs, "그래프는?");
            XWPFParagraph next = paragraphs.get(question + 1);
            assertThat(next.getStyleID()).isEqualTo("Figure");
            assertThat(next.getRuns()).anySatisfy(r -> assertThat(r.getEmbeddedPictures()).isNotEmpty());
            // 6.6cm = 2376000 EMU(1cm = 360000 EMU). pandoc이 인치를 거쳐 1~2 EMU 어긋나게 쓴다
            var extent = java.util.regex.Pattern.compile("<wp:extent cx=\"(\\d+)\"").matcher(next.getCTP().xmlText());
            assertThat(extent.find()).isTrue();
            assertThat(Long.parseLong(extent.group(1))).isBetween(2375000L, 2377000L);
            // 그림형 보기 문제(1번)에는 보기 줄이 없고, 보통 보기 문제(2번)만 Choices 단락이 있다
            assertThat(paragraphs.subList(0, indexOf(paragraphs, "값은?")))
                    .noneSatisfy(p -> assertThat(p.getStyleID()).startsWith("Choices"));
            assertThat(paragraphs).filteredOn(p -> p.getStyleID() != null && p.getStyleID().startsWith("Choices"))
                    .singleElement().satisfies(p -> assertThat(p.getText()).contains("①").contains("②"));
        }
    }

    @Test
    void 그림형_보기의_정답지는_정답_줄과_빠른_정답표를_평소대로_넣는다() throws Exception {
        var result = renderer.render(request(true), dir.resolve("work"));

        try (InputStream in = Files.newInputStream(result.output()); XWPFDocument doc = new XWPFDocument(in)) {
            List<XWPFParagraph> paragraphs = doc.getParagraphs();
            int figure = indexOf(paragraphs, "그래프는?") + 1;
            assertThat(paragraphs.get(figure).getStyleID()).isEqualTo("Figure");
            assertThat(paragraphs.get(figure + 1).getStyleID()).isEqualTo("Answer");
            assertThat(paragraphs.get(figure + 1).getText()).isEqualTo("정답 ②");
            assertThat(doc.getTables().get(0).getRow(1).getCell(1).getText()).isEqualTo("②");
        }
    }

    @Test
    void 그림형_보기_문제도_학생용과_정답지_모두_역변환_비교를_통과한다() {
        var verifier = new RoundtripVerifier(pandoc,
                PandocTestSupport.worksheetDir().resolve("filters").resolve(LuaFilters.TABLES_FILE));

        for (boolean answers : new boolean[] {false, true}) {
            var result = renderer.render(request(answers), dir.resolve("work"));
            VerifyReport report = verifier.verify(dir.resolve("worksheet.md"), result.output(), dir.resolve("work"));

            assertThat(report.units()).extracting(VerifyReport.UnitResult::key).containsExactly("1", "2");
            assertThat(report.mismatches()).as(answers ? "정답지" : "학생용").isEmpty();
        }
    }

    private static int indexOf(List<XWPFParagraph> paragraphs, String text) {
        for (int i = 0; i < paragraphs.size(); i++) {
            if (paragraphs.get(i).getText().contains(text)) {
                return i;
            }
        }
        throw new AssertionError("단락을 찾을 수 없음: " + text);
    }

    private WorksheetRenderer.Request request(boolean answers) {
        return new WorksheetRenderer.Request(dir.resolve("worksheet.md"), dir, dir.resolve("template.docx"), answers,
                Map.of("학원명", "율현수학", "시험제목", "그림형 보기", "날짜", "2026-10-11", "문제지번호", "WS-0001"),
                dir.resolve("out").resolve(answers ? "answers.docx" : "student.docx"));
    }
}
