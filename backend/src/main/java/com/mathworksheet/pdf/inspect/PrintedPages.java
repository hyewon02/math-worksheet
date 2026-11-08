package com.mathworksheet.pdf.inspect;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 파일 안 쪽마다 책에 인쇄된 쪽 번호를 정한다(설계서 5장 A-2).
 * <p>
 * 출처: ① 쪽 레이블(실제 쪽 번호일 때, 실물: 출판사 C) ② 글자 층 꼬리말(실물: 출판사 B) ③ Mathpix {@code page_info}(실물: 출판사 A)
 * ④ 앞뒤 쪽에서 추정. 꼬리말·Mathpix 값은 이웃 쪽과 "인쇄 번호 − 파일 쪽"이 같을 때만 믿는다(본문 숫자를 잘못 집는 일을 막음).
 * 부록처럼 번호가 건너뛰는 곳(실물: 235 → 276) 사이의 번호 없는 쪽은 비워 둔다.
 */
public final class PrintedPages {

    public enum Source { LABEL, FOOTER, MATHPIX, INFERRED, INFERRED_EDGE }

    /** @param number 인쇄 쪽 번호, 모르면 null */
    public record Printed(int page, Integer number, Source source) {
    }

    /** 이웃으로 인정하는 거리(쪽) */
    static final int WINDOW = 4;
    /** 꼬리말로 보는 아래쪽 비율 */
    static final double FOOTER_ZONE = 0.88;

    private static final Pattern LEADING = Pattern.compile("^(\\d{1,3})(?:\\s|$)");
    private static final Pattern TRAILING = Pattern.compile("(?:^|\\s)(\\d{1,3})$");

    private PrintedPages() {
    }

    /**
     * @param pageCount 파일 쪽 수
     * @param labels    쪽 레이블(없거나 1부터의 기본값이면 null)
     * @param footers   쪽 → 꼬리말에서 찾은 번호 후보
     * @param mathpix   쪽 → Mathpix page_info에서 찾은 번호 후보(변환 전이면 빈 맵)
     */
    public static List<Printed> resolve(int pageCount, List<String> labels, Map<Integer, Integer> footers,
                                        Map<Integer, Integer> mathpix) {
        Integer[] number = new Integer[pageCount + 1];
        Source[] source = new Source[pageCount + 1];
        if (labels != null) {
            for (int p = 1; p <= pageCount && p <= labels.size(); p++) {
                String l = labels.get(p - 1);
                if (l != null && l.matches("\\d{1,4}")) {
                    number[p] = Integer.parseInt(l);
                    source[p] = Source.LABEL;
                }
            }
        }
        accept(footers, number, source, Source.FOOTER);
        accept(mathpix, number, source, Source.MATHPIX);
        infer(number, source);
        List<Printed> out = new ArrayList<>();
        for (int p = 1; p <= pageCount; p++) {
            out.add(new Printed(p, number[p], source[p]));
        }
        return out;
    }

    /** 이미 정해진 값이나 같은 출처의 다른 후보와 오프셋이 맞는 후보만 받는다 */
    private static void accept(Map<Integer, Integer> candidates, Integer[] number, Source[] source, Source kind) {
        for (Map.Entry<Integer, Integer> c : candidates.entrySet()) {
            int p = c.getKey();
            if (p < 1 || p >= number.length || number[p] != null) {
                continue;
            }
            int offset = c.getValue() - p;
            boolean agrees = false;
            for (int q = Math.max(1, p - WINDOW); q <= Math.min(number.length - 1, p + WINDOW) && !agrees; q++) {
                if (q == p) {
                    continue;
                }
                Integer other = number[q] != null ? number[q] : candidates.get(q);
                agrees = other != null && other - q == offset;
            }
            if (agrees) {
                number[p] = c.getValue();
                source[p] = kind;
            }
        }
    }

    private static void infer(Integer[] number, Source[] source) {
        int n = number.length - 1;
        for (int p = 1; p <= n; p++) {
            if (number[p] != null) {
                continue;
            }
            Integer prev = null;
            Integer next = null;
            for (int q = p - 1; q >= 1 && prev == null; q--) {
                if (number[q] != null && source[q] != Source.INFERRED && source[q] != Source.INFERRED_EDGE) {
                    prev = q;
                }
            }
            for (int q = p + 1; q <= n && next == null; q++) {
                if (number[q] != null && source[q] != Source.INFERRED && source[q] != Source.INFERRED_EDGE) {
                    next = q;
                }
            }
            if (prev != null && next != null) {
                if (number[next] - next == number[prev] - prev) {
                    number[p] = number[prev] + (p - prev);
                    source[p] = Source.INFERRED;
                }
            } else if (prev == null && next != null) {
                // 맨 앞 도입 쪽(실물: 출판사 B 186~189는 번호가 인쇄되지 않음). 첫 번호에서 거꾸로 센다
                int value = number[next] - (next - p);
                if (value >= 1) {
                    number[p] = value;
                    source[p] = Source.INFERRED_EDGE;
                }
            } else if (prev != null && next == null) {
                number[p] = number[prev] + (p - prev);
                source[p] = Source.INFERRED_EDGE;
            }
        }
    }

    /** 쪽 아래쪽 줄에서 맨 앞이나 맨 끝의 1~3자리 숫자. "264쪽"처럼 쪽 참조는 뺀다. 가장 아래 줄을 고른다 */
    public static Integer footerNumber(PageText page) {
        TextLine best = null;
        Integer value = null;
        for (TextLine l : page.lines()) {
            if (l.y() < page.height() * FOOTER_ZONE || l.text().endsWith("쪽")) {
                continue;
            }
            String t = l.text().strip();
            Matcher m = LEADING.matcher(t);
            Matcher e = TRAILING.matcher(t);
            Integer v = m.find() ? Integer.valueOf(m.group(1)) : e.find() ? Integer.valueOf(e.group(1)) : null;
            if (v != null && (best == null || l.y() > best.y())) {
                best = l;
                value = v;
            }
        }
        return value;
    }

    /** 쪽 레이블이 1, 2, 3…인 기본값이면 쓸모없다(실물: 출판사 A) */
    public static boolean isDefault(List<String> labels) {
        for (int i = 0; i < labels.size(); i++) {
            if (!String.valueOf(i + 1).equals(labels.get(i))) {
                return false;
            }
        }
        return true;
    }
}
