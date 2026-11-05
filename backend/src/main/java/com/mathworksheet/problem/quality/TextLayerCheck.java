package com.mathworksheet.problem.quality;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.PdfProblemSplitter;

/**
 * 무료 글자 대조(설계서 5장 A-10, 11-05): 본문에 쓰인 Mathpix 줄의 한글이 같은 자리 PDF 글자 층에 차례대로 있는지 본다.
 * 수식은 글자 층에서 깨지므로 비교하지 않는다. 글자 층이 없거나 깨진 책은 근거가 없어 건너뛴다. 표시만 하고 본문은 바꾸지 않는다(절대 원칙 1).
 */
public final class TextLayerCheck {

    /** 글자 층과 다른 줄 하나 */
    public record Diff(int page, String mathpix, String layer, int missing) {
    }

    private static final Pattern MATH = Pattern.compile("(?s)\\\\\\(.*?\\\\\\)|\\\\\\[.*?\\\\\\]");
    /** 이보다 한글이 적은 줄은 비교하지 않는다 */
    private static final int MIN_HANGUL = 4;

    private TextLayerCheck() {
    }

    /** 확인 필요 사유. 다른 줄이 없으면 null. 원본 글자는 선생님이 대조하기 쉽게 보여 줄 뿐 저장 본문에 쓰지 않는다 */
    public static String reason(String body, List<PdfProblemSplitter.PageInput> pages) {
        List<Diff> diffs = diffs(body, pages);
        if (diffs.isEmpty()) {
            return null;
        }
        String layer = diffs.getFirst().layer();
        return "글자가 원본과 다를 수 있음(원본: " + (layer.length() > 40 ? layer.substring(0, 40) + "…" : layer) + ")";
    }

    /** @return 글자 층에 없는 한글이 있는 줄(많이 다른 순) */
    public static List<Diff> diffs(String body, List<PdfProblemSplitter.PageInput> pages) {
        return check(body, pages, new int[2]);
    }

    /** @param counts [0] 비교한 줄 수, [1] 글자 층이 없어 건너뛴 줄 수(측정용) */
    public static List<Diff> check(String body, List<PdfProblemSplitter.PageInput> pages, int[] counts) {
        List<Diff> out = new ArrayList<>();
        for (PdfProblemSplitter.PageInput in : pages) {
            MathpixPage page = in.mathpix();
            PageText text = in.text();
            if (text == null || page.width() == 0) {
                continue;
            }
            double s = text.width() / page.width();
            for (Line line : page.lines()) {
                if (line.text() == null || !line.is("text") && !line.is("list_item")) {
                    continue;
                }
                String t = line.text().strip();
                if (t.isEmpty() || !body.contains(t)) {
                    continue;
                }
                String mine = hangul(MATH.matcher(t).replaceAll(""));
                if (mine.length() < MIN_HANGUL) {
                    continue;
                }
                String layer = hangul(layerAt(line.region(), text, s));
                if (layer.isEmpty()) {
                    counts[1]++;
                    continue;
                }
                counts[0]++;
                int missing = mine.length() - common(mine, layer);
                if (missing > 0) {
                    out.add(new Diff(page.page(), t, layerAt(line.region(), text, s), missing));
                }
            }
        }
        out.sort(Comparator.comparingInt(Diff::missing).reversed());
        return out;
    }

    private static String layerAt(Region r, PageText text, double s) {
        List<TextLine> hit = new ArrayList<>();
        for (TextLine t : text.lines()) {
            if (t.y() < (r.y() + r.height()) * s && t.bottom() > r.y() * s && t.x() < (r.x() + r.width()) * s && t.right() > r.x() * s) {
                hit.add(t);
            }
        }
        hit.sort(Comparator.comparingDouble(TextLine::x));
        StringBuilder b = new StringBuilder();
        hit.forEach(t -> b.append(t.text()).append(' '));
        return b.toString().strip();
    }

    /** 한글 음절만 남긴다. 글자 층의 기호 글자(㈏ → (나))는 비교할 때만 풀어 본다 */
    static String hangul(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).toCharArray()) {
            if (c >= '가' && c <= '힣') {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** 가장 긴 공통 부분 수열의 길이 */
    static int common(String a, String b) {
        int[] prev = new int[b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            int[] row = new int[b.length() + 1];
            for (int j = 1; j <= b.length(); j++) {
                row[j] = a.charAt(i - 1) == b.charAt(j - 1) ? prev[j - 1] + 1 : Math.max(prev[j], row[j - 1]);
            }
            prev = row;
        }
        return prev[b.length()];
    }
}
