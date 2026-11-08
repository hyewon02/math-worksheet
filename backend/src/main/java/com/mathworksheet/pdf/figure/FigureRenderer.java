package com.mathworksheet.pdf.figure;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem;

/**
 * 문제 그림을 PDF 원본에서 다시 그려 잘라낸다(설계서 9장, 실험 E2의 정식판). 캡처가 아니라 PDF를 600dpi로 렌더링하므로
 * 선과 글자가 선명하다.
 * <ul>
 *   <li>좌표: Mathpix 쪽 이미지 px × (렌더링 폭 / Mathpix 쪽 폭). PDFBox는 CropBox를 그리므로 재단 여백 보정이 필요 없다.</li>
 *   <li>그림 영역 안의 {@code page_info}(난이도 점 아이콘 등, 실물: 출판사 A)는 흰색으로 지운다.</li>
 *   <li>아주 작은 그림(인물 아이콘 등)은 버린다.</li>
 *   <li>흑백 인쇄용으로 회색조로 바꾼다. 색이 많이 든 그림은 흑백에서 구분이 사라질 수 있어 확인 필요로 남긴다.</li>
 * </ul>
 */
public final class FigureRenderer {

    public static final float DPI = 600;
    /** Mathpix px 기준 이보다 작은 그림은 아이콘으로 보고 버린다(약 250dpi에서 1.2cm) */
    static final int MIN_SIDE_PX = 120;
    /** 그림 둘레 여백(Mathpix px) */
    static final int PAD_PX = 6;
    /** 채도 높은 점이 이 비율을 넘으면 색 그림 */
    static final double COLORFUL_RATIO = 0.03;

    /**
     * @param file     저장한 PNG(버린 그림이면 null)
     * @param widthCm  인쇄 크기(원본 그대로) 너비
     * @param colorful 색이 많이 든 그림(흑백 인쇄 확인 필요)
     */
    public record Rendered(String marker, int page, Path file, int widthPx, int heightPx, double widthCm, double heightCm,
                           boolean colorful, String skipped) {
    }

    private FigureRenderer() {
    }

    public static List<Rendered> render(Path pdf, List<ExtractedProblem> problems, Map<Integer, MathpixPage> pages, Path outDir) {
        List<Rendered> out = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            PDFRenderer renderer = new PDFRenderer(doc);
            // 600dpi 쪽 그림은 한 장에 100MB 가까이 된다. 바로 앞 쪽 하나만 들고 있는다
            int cachedPage = -1;
            BufferedImage cached = null;
            Files.createDirectories(outDir);
            for (ExtractedProblem p : problems) {
                for (ExtractedProblem.Figure f : p.figures()) {
                    MathpixPage mp = pages.get(f.page());
                    Region r = f.region();
                    if (r.width() < MIN_SIDE_PX || r.height() < MIN_SIDE_PX) {
                        out.add(new Rendered(f.marker(), f.page(), null, 0, 0, 0, 0, false, "작은 그림(아이콘)이라 뺌"));
                        continue;
                    }
                    if (f.page() != cachedPage) {
                        cached = null;
                        cached = renderer.renderImageWithDPI(f.page() - 1, DPI, ImageType.RGB);
                        cachedPage = f.page();
                    }
                    BufferedImage page = cached;
                    double s = (double) page.getWidth() / mp.width();
                    Cropped crop = crop(page, r, s);
                    erase(crop, r, s, mp);
                    boolean colorful = colorful(crop.image());
                    BufferedImage gray = grayscale(crop.image());
                    Path file = outDir.resolve(f.marker() + ".png");
                    ImageIO.write(gray, "png", file.toFile());
                    out.add(new Rendered(f.marker(), f.page(), file, gray.getWidth(), gray.getHeight(),
                            gray.getWidth() / DPI * 2.54, gray.getHeight() / DPI * 2.54, colorful, null));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("그림을 렌더링할 수 없습니다: " + pdf.getFileName(), e);
        }
        return out;
    }

    /** 잘라낸 그림과 그 왼쪽 위의 쪽 이미지 좌표 */
    record Cropped(BufferedImage image, int x0, int y0) {
    }

    static Cropped crop(BufferedImage page, Region r, double s) {
        int pad = (int) Math.round(PAD_PX * s);
        int x0 = Math.max(0, (int) Math.floor(r.x() * s) - pad);
        int y0 = Math.max(0, (int) Math.floor(r.y() * s) - pad);
        int x1 = Math.min(page.getWidth(), (int) Math.ceil((r.x() + r.width()) * s) + pad);
        int y1 = Math.min(page.getHeight(), (int) Math.ceil((r.y() + r.height()) * s) + pad);
        BufferedImage sub = new BufferedImage(x1 - x0, y1 - y0, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sub.createGraphics();
        g.drawImage(page.getSubimage(x0, y0, x1 - x0, y1 - y0), 0, 0, null);
        g.dispose();
        return new Cropped(sub, x0, y0);
    }

    /** 그림 영역과 겹치는 page_info(난이도 점·쪽 정보)를 흰색으로 지운다 */
    static void erase(Cropped crop, Region figure, double s, MathpixPage mp) {
        Graphics2D g = crop.image().createGraphics();
        g.setColor(Color.WHITE);
        for (Line l : mp.lines()) {
            Region r = l.region();
            boolean overlaps = r.x() < figure.right() && r.right() > figure.x() && r.y() < figure.bottom() && r.bottom() > figure.y();
            if (overlaps && (l.is("page_info") || l.text().strip().matches("[●○◯◉]{3,5}"))) {
                int pad = (int) Math.round(3 * s);
                g.fillRect((int) Math.floor(r.x() * s) - crop.x0() - pad, (int) Math.floor(r.y() * s) - crop.y0() - pad,
                        (int) Math.ceil(r.width() * s) + 2 * pad, (int) Math.ceil(r.height() * s) + 2 * pad);
            }
        }
        g.dispose();
    }

    static boolean colorful(BufferedImage img) {
        long colored = 0;
        long total = 0;
        float[] hsb = new float[3];
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                int rgb = img.getRGB(x, y);
                Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsb);
                total++;
                if (hsb[1] > 0.35f && hsb[2] > 0.25f) {
                    colored++;
                }
            }
        }
        return total > 0 && (double) colored / total > COLORFUL_RATIO;
    }

    /** 사람 눈 밝기(가중 평균)로 회색조 */
    static BufferedImage grayscale(BufferedImage img) {
        BufferedImage gray = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y);
                int v = (int) Math.round(0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF));
                gray.getRaster().setSample(x, y, 0, v);
            }
        }
        return gray;
    }
}
