package com.mathworksheet.worksheet.docx;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;

/**
 * 문제 안의 표를 앞뒤 단락과 한 덩어리로 묶는다(설계서 8장 "묶음 문제는 단·쪽에서 갈라지지 않게", 9장 표).
 * <p>
 * 문제·묶음 지문·보기 단락은 형식 파일 스타일에 "다음 단락과 함께"(keepNext)가 있어 사슬로 이어진다.
 * 그런데 Pandoc이 만드는 표 칸 단락(Compact 스타일)에는 keepNext가 없어 사슬이 표 뒤에서 끊기고,
 * 공통 지문의 표가 단 끝에 오면 하위 문제가 다음 단으로 떨어진다. Lua 필터에서는 표 칸 단락의
 * 단락 속성을 넣을 수 없고, 새 스타일을 쓰면 선생님이 만든 형식 파일에도 그 스타일이 있어야 하므로
 * Pandoc 결과를 여기서 고친다.
 * <p>
 * Word에서 표 칸 단락의 keepNext는 그 행을 다음 행과 묶고, 마지막 행이면 표를 뒤 단락과 묶는다.
 * 정답지의 빠른 정답표({@value #ANSWER_TABLE_STYLE})는 문제와 상관없고 길 수 있어 건드리지 않는다.
 * 채점 기준 표(Rubric)와 첫 쪽 난이도 표(DifficultyTable)는 행끼리만 묶고 마지막 행은 뒤 단락과 묶지 않는다.
 * 채점 기준 표 뒤는 서술형 풀이 공간(8cm 안팎)이라, 묶으면 문제 전체가 다음 단으로 밀려 단이 비기 때문이다.
 * 단락 속성만 더하므로 글자는 바뀌지 않는다.
 */
public class TableKeepTogether {

    public static final String ANSWER_TABLE_STYLE = "AnswerTable";
    /** 오른쪽 그림 배치용 표. 형식 파일에 없어도 되는 이름이다(테두리는 여기서 없앤다) */
    public static final String SIDE_FIGURE_STYLE = "SideFigure";
    /** 행끼리만 묶는 표(마지막 행은 뒤 단락과 묶지 않음) */
    public static final java.util.Set<String> ROWS_ONLY_STYLES = java.util.Set.of("Rubric", "DifficultyTable");

    /** docx 파일을 그 자리에서 고친다. @return keepNext를 새로 넣은 단락 수 */
    public int apply(Path docx) {
        try {
            XWPFDocument doc;
            try (InputStream in = Files.newInputStream(docx)) {
                doc = new XWPFDocument(in);
            }
            try (doc) {
                int added = apply(doc);
                if (added > 0) {
                    try (OutputStream out = Files.newOutputStream(docx)) {
                        doc.write(out);
                    }
                }
                return added;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("표를 문제와 묶을 수 없습니다: " + docx, e);
        }
    }

    /** @return keepNext를 새로 넣은 단락 수 */
    public int apply(XWPFDocument doc) {
        return visit(doc.getBodyElements());
    }

    private int visit(List<IBodyElement> elements) {
        int added = 0;
        for (IBodyElement element : elements) {
            if (element instanceof XWPFTable table && !ANSWER_TABLE_STYLE.equals(table.getStyleID())) {
                if (SIDE_FIGURE_STYLE.equals(table.getStyleID())) {
                    // 오른쪽 그림 배치용 표: 테두리·칸 여백 없이 글과 그림만 나란히. 형식 파일의 기본 표 스타일에 테두리가 있어 "없음"을 직접 적는다
                    XWPFTable.XWPFBorderType none = XWPFTable.XWPFBorderType.NONE;
                    table.setTopBorder(none, 0, 0, "auto");
                    table.setBottomBorder(none, 0, 0, "auto");
                    table.setLeftBorder(none, 0, 0, "auto");
                    table.setRightBorder(none, 0, 0, "auto");
                    table.setInsideHBorder(none, 0, 0, "auto");
                    table.setInsideVBorder(none, 0, 0, "auto");
                    table.setCellMargins(0, 0, 0, 0);
                    added++;
                }
                boolean rowsOnly = table.getStyleID() != null && ROWS_ONLY_STYLES.contains(table.getStyleID());
                List<XWPFTableRow> rows = table.getRows();
                for (XWPFTableRow row : rowsOnly ? rows.subList(0, Math.max(0, rows.size() - 1)) : rows) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        for (XWPFParagraph paragraph : cell.getParagraphs()) {
                            added += keepNext(paragraph);
                        }
                        added += visit(cell.getBodyElements().stream()
                                .filter(XWPFTable.class::isInstance).toList());
                    }
                }
            }
        }
        return added;
    }

    private static int keepNext(XWPFParagraph paragraph) {
        CTPPr ppr = paragraph.getCTP().isSetPPr() ? paragraph.getCTP().getPPr() : paragraph.getCTP().addNewPPr();
        if (ppr.isSetKeepNext()) {
            return 0;
        }
        ppr.addNewKeepNext();
        return 1;
    }
}
