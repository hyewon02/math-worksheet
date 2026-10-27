package com.mathworksheet.pdf.convert;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/** 쪽 목록 "5,11,19-20" ↔ 쪽 번호 집합. Mathpix {@code page_ranges} 형식과 같다(1부터) */
public final class PageSet {

    private PageSet() {
    }

    public static SortedSet<Integer> parse(String ranges) {
        SortedSet<Integer> pages = new TreeSet<>();
        for (String part : ranges.split(",")) {
            String p = part.strip();
            if (p.isEmpty()) {
                continue;
            }
            int dash = p.indexOf('-');
            int from = Integer.parseInt(dash < 0 ? p : p.substring(0, dash).strip());
            int to = dash < 0 ? from : Integer.parseInt(p.substring(dash + 1).strip());
            if (from < 1 || to < from) {
                throw new IllegalArgumentException("쪽 범위가 잘못되었습니다: " + p);
            }
            for (int i = from; i <= to; i++) {
                pages.add(i);
            }
        }
        return pages;
    }

    public static String format(SortedSet<Integer> pages) {
        List<String> parts = new ArrayList<>();
        Integer start = null;
        Integer prev = null;
        for (int p : pages) {
            if (start == null) {
                start = p;
            } else if (p != prev + 1) {
                parts.add(start.equals(prev) ? "" + start : start + "-" + prev);
                start = p;
            }
            prev = p;
        }
        if (start != null) {
            parts.add(start.equals(prev) ? "" + start : start + "-" + prev);
        }
        return String.join(",", parts);
    }
}
