package com.mathworksheet.book.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.PdfConversion;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.book.repository.PdfConversionRepository;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;

/**
 * AI 본문 대조에 보낼 원본 그림(설계서 5장 B). 원본 쪽에서 저장 본문에 쓰인 Mathpix 줄이 있는 곳만 잘라 낸다.
 * 위치를 모르면 쪽 전체를 보낸다. 화면용 원본 쪽(110dpi)보다 글자를 읽기 좋게 150dpi로 그린다.
 */
@Component
public class SourceCrops {

    static final float DPI = 150;
    /** 줄이 짧으면(예: "그림") 다른 문제에도 있어 위치를 잘못 잡는다 */
    static final int MIN_LINE = 6;
    /** 위치 둘레 여백(Mathpix px) */
    static final int PAD = 24;

    private final BookFileRepository files;
    private final PdfConversionRepository conversions;
    private final BookPages pages;

    public SourceCrops(BookFileRepository files, PdfConversionRepository conversions, BookPages pages) {
        this.files = files;
        this.conversions = conversions;
        this.pages = pages;
    }

    /** @param text 저장 본문(보기 포함). 이 글에 들어 있는 줄로 문제 위치를 찾는다 */
    public byte[] crop(Long fileId, int filePage, String text) {
        BookFile file = files.findById(fileId).orElse(null);
        if (file == null) {
            return null;
        }
        Path pdf = pages.pdf(file);
        if (!Files.exists(pdf)) {
            return null;
        }
        MathpixPage mp = conversions.findByBookFileIdOrderByFilePageAsc(fileId).stream()
                .filter(c -> c.getFilePage() == filePage).findFirst().map(PdfConversion::getLinesJson)
                .map(MathpixPage::parse).orElse(null);
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            if (filePage < 1 || filePage > doc.getNumberOfPages()) {
                return null;
            }
            BufferedImage page = new PDFRenderer(doc).renderImageWithDPI(filePage - 1, DPI, ImageType.GRAY);
            Region r = mp == null ? null : area(mp, text);
            BufferedImage out = page;
            if (r != null && mp.width() > 0) {
                double s = (double) page.getWidth() / mp.width();
                int x0 = clamp((int) Math.floor((r.x() - PAD) * s), page.getWidth());
                int y0 = clamp((int) Math.floor((r.y() - PAD) * s), page.getHeight());
                int x1 = clamp((int) Math.ceil((r.x() + r.width() + PAD) * s), page.getWidth());
                int y1 = clamp((int) Math.ceil((r.y() + r.height() + PAD) * s), page.getHeight());
                if (x1 - x0 > 20 && y1 - y0 > 20) {
                    out = page.getSubimage(x0, y0, x1 - x0, y1 - y0);
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("원본 쪽을 그릴 수 없습니다", e);
        }
    }

    /** 본문에 들어 있는 줄을 모두 감싸는 영역. 그 줄 사이에 있는 그림·표 줄도 함께. 못 찾으면 null */
    static Region area(MathpixPage mp, String text) {
        List<Region> hit = new ArrayList<>();
        for (Line line : mp.lines()) {
            if (line.text() == null || line.region() == null) {
                continue;
            }
            String t = line.text().strip();
            if (t.length() >= MIN_LINE && text.contains(t)) {
                hit.add(line.region());
            }
        }
        if (hit.isEmpty()) {
            return null;
        }
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = 0, y1 = 0;
        for (Region r : hit) {
            x0 = Math.min(x0, r.x());
            y0 = Math.min(y0, r.y());
            x1 = Math.max(x1, r.x() + r.width());
            y1 = Math.max(y1, r.y() + r.height());
        }
        // 그림·표: 글 줄 범위 안에서 시작하고 가로로 겹치거나 붙은 것(오른쪽 그림, 글과 보기 사이 그림)
        int top = y0, bottom = y1;
        for (Line line : mp.lines()) {
            Region r = line.region();
            if (r == null || line.is("text") || line.is("list_item")) {
                continue;
            }
            boolean starts = r.y() >= top - PAD && r.y() < bottom;
            boolean near = r.x() < x1 + PAD * 4 && r.x() + r.width() > x0 - PAD;
            if (starts && near) {
                x0 = Math.min(x0, r.x());
                x1 = Math.max(x1, r.x() + r.width());
                y0 = Math.min(y0, r.y());
                y1 = Math.max(y1, r.y() + r.height());
            }
        }
        return new Region(x0, y0, x1 - x0, y1 - y0);
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(v, max));
    }
}
