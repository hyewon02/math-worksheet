package com.mathworksheet.pdf.inspect;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDPageLabels;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;

/**
 * PDF를 비용 없이 조사한다(설계서 5장 A-1·A-2, 실험 E0의 정식판): 쪽 수, 책갈피, 쪽 레이블, 글자 층 품질,
 * 쪽마다 인쇄 쪽 번호. Mathpix 결과가 있으면 그 쪽 번호도 함께 써서 정한다.
 */
public final class PdfInspector {

    /** 한글이 이 비율보다 적으면 글자 층이 깨진 책으로 본다(실측 후 다시 정함, 설계서 15장) */
    public static final double BROKEN_HANGUL_RATIO = 0.6;
    /** 이보다 글자가 적은 쪽은 품질 판단에서 뺀다(그림·빈 쪽) */
    static final int MIN_LETTERS = 20;

    public enum TextLayer { OK, BROKEN, NONE }

    public record OutlineItem(String title, Integer page, int depth) {
    }

    public record PageInfo(int page, String label, Integer printed, PrintedPages.Source printedSource,
                           Integer footer, double hangulRatio, int letters, String firstLine) {
    }

    /**
     * @param hangulRatio 글자가 충분한 쪽들의 한글 비율(전체)
     */
    public record Inspection(String file, String sha256, int pageCount, double cropWidth, double cropHeight,
                             List<OutlineItem> outline, boolean labelsUsable, TextLayer textLayer, double hangulRatio,
                             List<PageInfo> pages) {
    }

    private PdfInspector() {
    }

    public static Inspection inspect(Path pdf) {
        return inspect(pdf, Map.of());
    }

    /** @param mathpixPrinted 쪽 → Mathpix page_info의 쪽 번호(변환한 쪽만) */
    public static Inspection inspect(Path pdf, Map<Integer, Integer> mathpixPrinted) {
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            int n = doc.getNumberOfPages();
            List<PageText> texts = TextLayerReader.read(doc);
            List<String> labels = labels(doc);
            boolean labelsUsable = labels != null && !PrintedPages.isDefault(labels);

            Map<Integer, Integer> footers = new LinkedHashMap<>();
            int hangul = 0;
            int letters = 0;
            for (PageText t : texts) {
                Integer f = PrintedPages.footerNumber(t);
                if (f != null) {
                    footers.put(t.page(), f);
                }
                PageText.LetterCount c = t.letters();
                if (c.total() >= MIN_LETTERS) {
                    hangul += c.hangul();
                    letters += c.total();
                }
            }
            List<PrintedPages.Printed> printed = PrintedPages.resolve(n, labelsUsable ? labels : null, footers, mathpixPrinted);

            List<PageInfo> pages = new ArrayList<>();
            for (PageText t : texts) {
                PageText.LetterCount c = t.letters();
                PrintedPages.Printed pr = printed.get(t.page() - 1);
                String first = t.lines().isEmpty() ? "" : t.lines().getFirst().text();
                pages.add(new PageInfo(t.page(), labels == null ? null : labels.get(t.page() - 1), pr.number(), pr.source(),
                        footers.get(t.page()), c.total() == 0 ? 0 : (double) c.hangul() / c.total(), c.total(),
                        first.length() > 40 ? first.substring(0, 40) : first));
            }
            double ratio = letters == 0 ? 0 : (double) hangul / letters;
            TextLayer layer = letters == 0 ? TextLayer.NONE : ratio < BROKEN_HANGUL_RATIO ? TextLayer.BROKEN : TextLayer.OK;
            var box = n == 0 ? null : doc.getPage(0).getCropBox();
            return new Inspection(pdf.getFileName().toString(), sha256(pdf), n, box == null ? 0 : box.getWidth(),
                    box == null ? 0 : box.getHeight(), outline(doc), labelsUsable, layer, ratio, pages);
        } catch (IOException e) {
            throw new UncheckedIOException("PDF를 열 수 없습니다: " + pdf.getFileName(), e);
        }
    }

    static List<String> labels(PDDocument doc) throws IOException {
        PDPageLabels labels = doc.getDocumentCatalog().getPageLabels();
        if (labels == null) {
            return null;
        }
        return Arrays.asList(labels.getLabelsByPageIndices());
    }

    static List<OutlineItem> outline(PDDocument doc) throws IOException {
        List<OutlineItem> items = new ArrayList<>();
        var root = doc.getDocumentCatalog().getDocumentOutline();
        if (root != null) {
            walk(doc, root, 0, items);
        }
        return items;
    }

    private static void walk(PDDocument doc, PDOutlineNode node, int depth, List<OutlineItem> out) throws IOException {
        for (PDOutlineItem item : node.children()) {
            var page = item.findDestinationPage(doc);
            out.add(new OutlineItem(item.getTitle(), page == null ? null : doc.getPages().indexOf(page) + 1, depth));
            walk(doc, item, depth + 1, out);
        }
    }

    public static String sha256(Path file) {
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
