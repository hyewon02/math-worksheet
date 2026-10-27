package com.mathworksheet.pdf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDPageLabelRange;
import org.apache.pdfbox.pdmodel.common.PDPageLabels;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * 테스트용 작은 PDF. 출판사 PDF는 저장소에 넣지 않으므로(저작권) 필요한 구조만 흉내 낸다.
 * 글꼴은 내장 Helvetica라 영문·숫자만 쓴다. 좌표는 CropBox 왼쪽 위 기준 pt.
 */
public final class TestPdfs {

    public record Text(String text, float x, float yFromTop, float size) {
    }

    public record Box(float x, float yFromTop, float width, float height) {
    }

    public static final class Page {
        final List<Text> texts = new ArrayList<>();
        final List<Box> boxes = new ArrayList<>();

        public Page text(String text, float x, float yFromTop) {
            texts.add(new Text(text, x, yFromTop, 10));
            return this;
        }

        /** 벡터 사각형(그림 흉내) */
        public Page box(float x, float yFromTop, float width, float height) {
            boxes.add(new Box(x, yFromTop, width, height));
            return this;
        }
    }

    private final List<Page> pages = new ArrayList<>();
    private Integer labelStart;
    private float margin;

    public static TestPdfs create() {
        return new TestPdfs();
    }

    public Page page() {
        Page p = new Page();
        pages.add(p);
        return p;
    }

    /** 쪽 레이블을 이 번호부터 */
    public TestPdfs labelsFrom(int start) {
        this.labelStart = start;
        return this;
    }

    /** MediaBox를 사방으로 이만큼 키우고 CropBox는 그대로(재단 여백 흉내) */
    public TestPdfs bleed(float margin) {
        this.margin = margin;
        return this;
    }

    public Path save(Path file) {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            float w = 595;
            float h = 765;
            for (Page p : pages) {
                PDPage page = new PDPage(new PDRectangle(w + 2 * margin, h + 2 * margin));
                page.setCropBox(new PDRectangle(margin, margin, w, h));
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    for (Box b : p.boxes) {
                        cs.addRect(margin + b.x(), margin + h - b.yFromTop() - b.height(), b.width(), b.height());
                        cs.stroke();
                    }
                    for (Text t : p.texts) {
                        cs.beginText();
                        cs.setFont(font, t.size());
                        cs.newLineAtOffset(margin + t.x(), margin + h - t.yFromTop() - t.size());
                        cs.showText(t.text());
                        cs.endText();
                    }
                }
            }
            if (labelStart != null) {
                PDPageLabels labels = new PDPageLabels(doc);
                PDPageLabelRange range = new PDPageLabelRange();
                range.setStyle(PDPageLabelRange.STYLE_DECIMAL);
                range.setStart(labelStart);
                labels.setLabelItem(0, range);
                doc.getDocumentCatalog().setPageLabels(labels);
            }
            doc.save(file.toFile());
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
