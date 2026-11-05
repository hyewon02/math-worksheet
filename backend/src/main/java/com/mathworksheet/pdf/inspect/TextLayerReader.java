package com.mathworksheet.pdf.inspect;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * PDF 글자 층을 쪽별 줄 조각(글자 + 위치)으로 읽는다(무료, 설계서 4장).
 * <p>
 * 수식 글꼴은 엉뚱한 글자로 나오고(°→ù), 출판사에 따라 한글도 깨진다. 여기서 읽은 글자는 구조 단서(쪽 번호, 문제 번호,
 * 정답지 머리)와 대조에만 쓰고 문제 본문으로 쓰지 않는다(CLAUDE.md 절대 원칙 1).
 */
public final class TextLayerReader {

    private TextLayerReader() {
    }

    public static List<PageText> read(PDDocument doc) {
        List<PageText> pages = new ArrayList<>();
        for (int i = 0; i < doc.getNumberOfPages(); i++) {
            pages.add(read(doc, i + 1));
        }
        return pages;
    }

    /** @param page 1부터 */
    public static PageText read(PDDocument doc, int page) {
        PDPage p = doc.getPage(page - 1);
        PDRectangle crop = p.getCropBox();
        Collector collector;
        try {
            collector = new Collector();
            collector.setStartPage(page);
            collector.setEndPage(page);
            collector.writeText(doc, Writer.nullWriter());
        } catch (IOException e) {
            throw new UncheckedIOException("글자 층을 읽을 수 없습니다: " + page + "쪽", e);
        }
        return new PageText(page, crop.getWidth(), crop.getHeight(), List.copyOf(collector.lines));
    }

    /**
     * PDFBox는 한 줄을 단어마다 writeString으로 넘기고 사이에 writeWordSeparator, 끝에 writeLineSeparator를 부른다.
     * 줄 끝에서 모은 단어를 한 줄로 만든다.
     */
    private static final class Collector extends PDFTextStripper {

        final List<TextLine> lines = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private double minX;
        private double minY;
        private double maxX;
        private double maxY;
        private double minFont;

        Collector() throws IOException {
            setSortByPosition(false);
            reset();
        }

        @Override
        protected void writeString(String word, List<TextPosition> positions) {
            text.append(word);
            for (TextPosition t : positions) {
                // YDirAdj는 위에서 잰 글자 기준선. 글자 높이만큼 위가 글자 윗변이다
                double h = Math.max(t.getHeightDir(), 1);
                minX = Math.min(minX, t.getXDirAdj());
                maxX = Math.max(maxX, t.getXDirAdj() + t.getWidthDirAdj());
                minY = Math.min(minY, t.getYDirAdj() - h);
                maxY = Math.max(maxY, t.getYDirAdj());
                minFont = Math.min(minFont, t.getFontSizeInPt());
            }
        }

        @Override
        protected void writeWordSeparator() {
            text.append(' ');
        }

        @Override
        protected void writeLineSeparator() {
            flush();
        }

        @Override
        protected void endPage(org.apache.pdfbox.pdmodel.PDPage page) throws IOException {
            flush();
            super.endPage(page);
        }

        private void flush() {
            String s = text.toString().strip();
            boolean trailingSpace = !s.isEmpty() && Character.isWhitespace(text.charAt(text.length() - 1));
            if (!s.isEmpty() && maxX > minX) {
                lines.add(new TextLine(s, minX, minY, maxX - minX, maxY - minY, minFont == Double.MAX_VALUE ? 0 : minFont, trailingSpace));
            }
            reset();
        }

        private void reset() {
            text.setLength(0);
            minX = Double.MAX_VALUE;
            minFont = Double.MAX_VALUE;
            minY = Double.MAX_VALUE;
            maxX = -Double.MAX_VALUE;
            maxY = -Double.MAX_VALUE;
        }
    }
}
