package com.mathworksheet.split;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.mathworksheet.split.OcrPage.Line;
import com.mathworksheet.split.ProblemSplitter.NumberPrefix;

/**
 * 나누기 영역에서 문제 본문을 잘라낸다. <b>글자를 고치지 않는다</b>(CLAUDE.md 절대 원칙 1).
 * <ol>
 *   <li>영역 안에 중심이 들어오는 줄을 원문 순서대로 고른다(쪽·소단원 번호 줄 제외)</li>
 *   <li>줄 글자를 구분자 없이 이어 붙인다. 이것이 원문 text의 해당 부분과 같다({@link OcrPage})</li>
 *   <li>사진에 적힌 문제 번호("04 ", "12.", "[3~4]")를 떼어 원번호로 옮긴다. 번호 줄 앞의 줄바꿈은 남긴다</li>
 *   <li>맨 앞 줄바꿈(앞 문제와의 구분)만 뗀다</li>
 * </ol>
 * 사진 두 장에 걸친 문제는 사진 순서대로 잇고, 사이에 줄바꿈이 없으면 하나 넣는다.
 */
public final class BodyCutter {

    private BodyCutter() {
    }

    /** 한 사진 안에서 이 항목이 차지하는 영역 */
    public record Piece(Long imageId, OcrPage page, List<Box> boxes) {
    }

    /** 고른 줄(어느 사진의 몇 번째 줄인지) */
    public record Picked(Long imageId, Line line) {
    }

    /**
     * @param raw     고른 줄을 이어 붙인 원문 그대로(번호·앞 줄바꿈 포함)
     * @param body    본문(번호와 맨 앞 줄바꿈을 뗀 것)
     * @param number  뗀 번호(원번호 칸). 없으면 null
     * @param removed 뗀 번호 글자 그대로(검사용: 이것을 제자리에 다시 넣으면 raw가 된다)
     */
    public record Cut(String raw, String body, String number, String removed, List<Picked> lines) {
    }

    public static List<Picked> pick(List<Piece> pieces) {
        List<Picked> picked = new ArrayList<>();
        for (Piece p : pieces) {
            for (Line l : p.page().lines()) {
                if (l.isContent() && p.boxes().stream().anyMatch(b -> b.containsCenterOf(l.box()))) {
                    picked.add(new Picked(p.imageId(), l));
                }
            }
        }
        return picked;
    }

    /**
     * @param stem true면 공통 지문(묶음 번호 "[3~4]"를 뗀다), false면 문제(문제 번호를 뗀다)
     */
    public static Cut cut(List<Piece> pieces, boolean stem) {
        List<Picked> lines = pick(pieces);
        ProblemSplitter.Kind wanted = stem ? ProblemSplitter.Kind.GROUP : ProblemSplitter.Kind.PROBLEM;

        // 번호 줄: 손글씨가 아닌 줄 중 처음으로 번호 모양이 나오는 줄
        int numberLine = -1;
        NumberPrefix prefix = null;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i).line();
            if (l.handwritten()) {
                continue;
            }
            Optional<NumberPrefix> found = ProblemSplitter.numberPrefix(l.text());
            if (found.isPresent()) {
                if (found.get().kind() == wanted) {
                    numberLine = i;
                    prefix = found.get();
                }
                break;
            }
        }

        StringBuilder raw = new StringBuilder();
        StringBuilder body = new StringBuilder();
        String removed = null;
        Long previousImage = null;
        for (int i = 0; i < lines.size(); i++) {
            Picked p = lines.get(i);
            String text = p.line().text();
            if (previousImage != null && !previousImage.equals(p.imageId()) && !text.startsWith("\n")) {
                raw.append('\n');
                body.append('\n');
            }
            previousImage = p.imageId();
            raw.append(text);
            if (i == numberLine) {
                int newlines = leadingNewlines(text);
                body.append(text, 0, newlines).append(text.substring(prefix.length()));
                removed = text.substring(newlines, prefix.length());
            } else {
                body.append(text);
            }
        }
        return new Cut(raw.toString(), stripLeadingNewlines(body.toString()), prefix == null ? null : prefix.number(),
                removed, lines);
    }

    private static int leadingNewlines(String s) {
        int n = 0;
        while (n < s.length() && (s.charAt(n) == '\n' || s.charAt(n) == '\r')) {
            n++;
        }
        return n;
    }

    private static String stripLeadingNewlines(String s) {
        return s.substring(leadingNewlines(s));
    }
}
