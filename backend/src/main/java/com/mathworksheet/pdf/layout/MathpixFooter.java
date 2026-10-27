package com.mathworksheet.pdf.layout;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.layout.MathpixPage.Line;

/** Mathpix {@code page_info} 줄에서 인쇄 쪽 번호와 정답 안내("정답 및 해설 » 302쪽")를 찾는다 */
public final class MathpixFooter {

    /** 쪽 아래쪽 비율(꼬리말 자리) */
    static final double ZONE = 0.88;
    private static final Pattern NUMBER = Pattern.compile("^\\d{1,3}$");
    private static final Pattern EDGE = Pattern.compile("^(\\d{1,3})\\s|\\s(\\d{1,3})$");
    public static final Pattern ANSWER_REF = Pattern.compile("정답\\s*(?:및|과)?\\s*(?:해설|풀이)\\s*[»▶>]+\\s*(\\d{1,3})\\s*쪽");

    private MathpixFooter() {
    }

    public static Integer number(MathpixPage page) {
        Integer best = null;
        int bestY = -1;
        for (Line l : page.lines()) {
            if (!l.is("page_info") || l.region().y() < page.height() * ZONE || l.text().strip().endsWith("쪽")) {
                continue;
            }
            String t = l.text().strip();
            Integer v = null;
            if (NUMBER.matcher(t).matches()) {
                v = Integer.parseInt(t);
            } else {
                Matcher m = EDGE.matcher(t);
                if (m.find()) {
                    v = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
                }
            }
            if (v != null && l.region().y() > bestY) {
                best = v;
                bestY = l.region().y();
            }
        }
        return best;
    }

    /** 문제 쪽의 정답 안내가 가리키는 정답지 쪽(없으면 null) */
    public static Integer answerReference(MathpixPage page) {
        for (Line l : page.lines()) {
            Matcher m = ANSWER_REF.matcher(l.text());
            if (m.find()) {
                return Integer.parseInt(m.group(1));
            }
        }
        return null;
    }
}
