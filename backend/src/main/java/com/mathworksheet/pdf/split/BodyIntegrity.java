package com.mathworksheet.pdf.split;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mathworksheet.pdf.layout.MathpixPage;

/**
 * 본문 불변 검사(CLAUDE.md 절대 원칙 1): 나눈 본문의 줄마다 공백을 뺀 글자가, 그 문제가 걸친 쪽의 Mathpix 줄 글자를
 * 읽은 순서대로 이은 것(공백 뺌)의 연속된 일부여야 한다. 그림 표시([그림:…])만 예외다.
 * 공백은 줄 잇기(이어지는 줄은 띄어 씀)에서만 생기므로 비교에서 뺀다. 저장하는 본문을 바꾸지 않는다.
 */
public final class BodyIntegrity {

    private BodyIntegrity() {
    }

    public static List<String> check(List<ExtractedProblem> problems, Map<Integer, MathpixPage> pages) {
        List<String> out = new ArrayList<>();
        for (ExtractedProblem p : problems) {
            StringBuilder hay = new StringBuilder();
            for (int n : p.pages()) {
                MathpixPage mp = pages.get(n);
                if (mp != null) {
                    mp.lines().forEach(l -> hay.append(squash(l.text())));
                }
            }
            String source = hay.toString();
            for (String line : p.body().split("\n")) {
                String s = squash(line.replaceAll("\\[그림:[^\\]]+]", ""));
                if (!s.isEmpty() && !source.contains(s)) {
                    out.add(p.page() + "쪽 " + (p.label() == null ? p.number() : p.label()) + ": \"" + abbreviate(line) + "\"");
                }
            }
        }
        return out;
    }

    static String squash(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "");
    }

    private static String abbreviate(String s) {
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }
}
