package com.mathworksheet.worksheet.docx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TableKeepTogetherTest {

    @TempDir
    Path dir;

    final TableKeepTogether keeper = new TableKeepTogether();

    @Test
    void 문제_안_표의_모든_칸_단락에_다음_단락과_함께를_건다() {
        XWPFDocument doc = new XWPFDocument();
        doc.createParagraph().createRun().setText("두 변수 사이의 관계가 다음 표와 같다.");
        XWPFTable table = doc.createTable(2, 3);
        table.getRow(1).getCell(2).setText("가");
        doc.createParagraph().createRun().setText("4. 식으로 나타내시오.");

        int added = keeper.apply(doc);

        assertThat(added).isEqualTo(6);
        assertThat(cellParagraphs(table)).allSatisfy(p -> assertThat(keepNext(p)).isTrue());
        assertThat(doc.getParagraphs()).as("표 밖 단락은 형식 파일 스타일에 맡긴다")
                .allSatisfy(p -> assertThat(keepNext(p)).isFalse());
    }

    @Test
    void 정답지의_빠른_정답표는_건드리지_않는다() {
        XWPFDocument doc = new XWPFDocument();
        XWPFTable answers = doc.createTable(3, 4);
        answers.setStyleID(TableKeepTogether.ANSWER_TABLE_STYLE);

        assertThat(keeper.apply(doc)).isZero();
        assertThat(cellParagraphs(answers)).allSatisfy(p -> assertThat(keepNext(p)).isFalse());
    }

    @Test
    void 채점_기준_표와_난이도_표는_행끼리만_묶고_마지막_행은_뒤_풀이_공간과_묶지_않는다() {
        for (String style : List.of("Rubric", "DifficultyTable")) {
            XWPFDocument doc = new XWPFDocument();
            XWPFTable table = doc.createTable(3, 2);
            table.setStyleID(style);

            assertThat(keeper.apply(doc)).as(style).isEqualTo(4);
            for (XWPFTableCell cell : table.getRow(0).getTableCells()) {
                assertThat(keepNext(cell.getParagraphs().get(0))).isTrue();
            }
            for (XWPFTableCell cell : table.getRow(2).getTableCells()) {
                assertThat(keepNext(cell.getParagraphs().get(0))).as(style + " 마지막 행").isFalse();
            }
        }
    }

    @Test
    void 이미_걸려_있으면_다시_넣지_않고_칸_글자는_그대로다() throws Exception {
        XWPFDocument doc = new XWPFDocument();
        XWPFTable table = doc.createTable(1, 2);
        table.getRow(0).getCell(0).setText("\\(x\\) 1");
        table.getRow(0).getCell(1).setText("줄기 잎");
        Path file = DocxFixtures.save(doc, dir.resolve("t.docx"));

        assertThat(keeper.apply(file)).isEqualTo(2);
        assertThat(keeper.apply(file)).as("두 번째 적용").isZero();

        try (InputStream in = Files.newInputStream(file); XWPFDocument out = new XWPFDocument(in)) {
            XWPFTable t = out.getTables().get(0);
            assertThat(t.getRow(0).getCell(0).getText()).isEqualTo("\\(x\\) 1");
            assertThat(t.getRow(0).getCell(1).getText()).isEqualTo("줄기 잎");
            assertThat(cellParagraphs(t)).allSatisfy(p -> assertThat(keepNext(p)).isTrue());
        }
    }

    public static List<XWPFParagraph> cellParagraphs(XWPFTable table) {
        List<XWPFParagraph> all = new ArrayList<>();
        for (XWPFTableRow row : table.getRows()) {
            for (XWPFTableCell cell : row.getTableCells()) {
                all.addAll(cell.getParagraphs());
            }
        }
        return all;
    }

    public static boolean keepNext(XWPFParagraph p) {
        return p.getCTP().isSetPPr() && p.getCTP().getPPr().isSetKeepNext();
    }
}
