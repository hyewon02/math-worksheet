package com.mathworksheet.problem.structure;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.problem.domain.ProblemType;

/**
 * 구조화(설계서 5장 5단계, 13장 10-09 결정): OCR 본문에서 보기 ①~⑤와 {@code <보기>} 상자를 나눈다.
 * <b>글자는 바꾸지 않는다.</b> 보기 번호 기호와 {@code <보기>} 머리글만 떼어 칸으로 옮기고, 상자는 {@code ::: bogi} 구역으로 감싼다.
 * <ul>
 *   <li>보기 번호는 ①~⑤와 (1)~(5)를 모두 받는다(Mathpix가 ①을 "(1)"로 돌려준다). 1부터 4~5개가 차례로 있어야 한다</li>
 *   <li>(1)~(5)는 소문항과 글자로 구별되지 않으므로 위치 조건을 함께 본다: 문제 끝부분, 짧은 보기, 한 줄에 2개 이상</li>
 *   <li>{@code <보기>} 상자: 머리글 {@code <보기>}·{@code <보 기>} 다음 줄이 ㄱ.(호환 자모 U+3131… 또는 첫가끝 자모 U+1100…)</li>
 * </ul>
 * 나누기를 확정할 때 한 번 실행한다. 검수 화면에서 선생님이 확인하고 고친다.
 */
public final class ProblemStructurer {

    private ProblemStructurer() {
    }

    public enum ChoiceStyle {
        /** 보기를 찾지 못함 */
        NONE,
        /** ①~⑤ */
        CIRCLED,
        /** (1)~(5): 검수 화면에 "보기로 인식했습니다, 확인하세요"를 띄운다 */
        PARENTHESIZED
    }

    /**
     * @param body        발문. {@code <보기>} 상자가 있으면 {@code ::: bogi} 구역 포함
     * @param choices     보기 내용(번호 기호 제외)
     * @param style       보기를 어떤 번호로 찾았는지
     * @param bogi        {@code <보기>} 상자를 찾았는지
     * @param type        유형 추천: 보기 ①이 있으면 객관식, 아니면 단답형
     * @param separators  떼어낸 글자들(번호 기호, 머리글, 사이 공백). 검사용
     */
    public record Structured(String body, List<String> choices, ChoiceStyle style, boolean bogi, ProblemType type,
                             List<String> separators) {
    }

    static final int MIN_CHOICES = 4;
    static final int MAX_CHOICES = 5;
    /** (1)~(5)를 보기로 볼 때 보기 하나의 최대 글자 수(공백 제외) */
    static final int PAREN_MAX_LENGTH = 30;
    /** 소문항은 보통 문장으로 끝난다("~구하시오.", "~인가?"). 보기는 그렇지 않다 */
    private static final Pattern SENTENCE_END = Pattern.compile("(다|오|요|까|가)\\s*[.?]?\\s*$|[?]\\s*$");

    private static final String CIRCLED = "①②③④⑤";
    private static final Pattern BOGI_HEADER = Pattern.compile("^[ \\t]*[<〈＜][ \\t]*보[ \\t]*기[ \\t]*[>〉＞][ \\t]*$");
    /** ㄱ. ㄴ. ㄷ. ㄹ. — 호환 자모와 첫가끝 자모 모두 */
    private static final Pattern BOGI_ITEM = Pattern.compile("^[ \\t]*[ㄱㄴㄷㄹᄀᄂᄃᄅ][ \\t]*[.．]");

    public static Structured structure(String text) {
        List<String> separators = new ArrayList<>();
        Choices found = findChoices(text);
        String body = text;
        List<String> choices = List.of();
        ChoiceStyle style = ChoiceStyle.NONE;
        if (found != null) {
            body = found.body();
            choices = found.contents();
            style = found.style();
            separators.addAll(found.separators());
        }
        Bogi bogi = wrapBogi(body);
        if (bogi != null) {
            body = bogi.body();
            separators.add(bogi.header());
        }
        boolean circledAnywhere = text.indexOf('①') >= 0;
        ProblemType type = style != ChoiceStyle.NONE || circledAnywhere ? ProblemType.CHOICE : ProblemType.SHORT;
        return new Structured(body, choices, style, bogi != null, type, separators);
    }

    /**
     * 보기 번호 종류를 이미 아는 경우(v2 책 등록: 같은 자리의 PDF 글자 층에 ①~⑤가 있어 객관식으로 판정함).
     * (1)~(5)의 위치 조건(짧은 보기 등)은 보지 않고 1부터 4~5개가 차례로 있는지만 본다. {@code <보기>} 상자는 감싸지 않는다.
     *
     * @return 보기를 나누지 못하면 null
     */
    public static Structured splitKnownChoices(String text) {
        Choices found = findChoices(text, ChoiceStyle.CIRCLED, true);
        if (found == null) {
            found = findChoices(text, ChoiceStyle.PARENTHESIZED, true);
        }
        if (found == null || found.contents().stream().anyMatch(String::isEmpty)) {
            return null;
        }
        return new Structured(found.body(), found.contents(), found.style(), false, ProblemType.CHOICE, found.separators());
    }

    // ---------- 보기 ①~⑤ ----------

    private record Marker(int start, int end) {
    }

    private record Choices(String body, List<String> contents, ChoiceStyle style, List<String> separators) {
    }

    private static Choices findChoices(String text) {
        Choices circled = findChoices(text, ChoiceStyle.CIRCLED, false);
        return circled != null ? circled : findChoices(text, ChoiceStyle.PARENTHESIZED, false);
    }

    /** @param known 보기임을 이미 앎: (1)~(5)의 위치 조건을 보지 않는다 */
    private static Choices findChoices(String text, ChoiceStyle style, boolean known) {
        List<Marker> ones = markers(text, 1, style, 0);
        // 뒤쪽 ①부터: 문제 끝부분의 보기를 찾는다
        for (int i = ones.size() - 1; i >= 0; i--) {
            List<Marker> seq = new ArrayList<>();
            seq.add(ones.get(i));
            for (int k = 2; k <= MAX_CHOICES; k++) {
                List<Marker> next = markers(text, k, style, seq.get(seq.size() - 1).end());
                if (next.isEmpty()) {
                    break;
                }
                seq.add(next.get(0));
            }
            if (seq.size() < MIN_CHOICES) {
                continue;
            }
            // 마지막 보기 뒤에 같은 모양의 번호가 더 있으면(⑥, (6)) 보기 목록이 아니다
            if (!markers(text, seq.size() + 1, style, seq.get(seq.size() - 1).end()).isEmpty()) {
                continue;
            }
            Choices c = cut(text, seq, style);
            if (style == ChoiceStyle.PARENTHESIZED && !known && !looksLikeChoices(text, seq, c.contents())) {
                continue;
            }
            return c;
        }
        return null;
    }

    private static Choices cut(String text, List<Marker> seq, ChoiceStyle style) {
        List<String> separators = new ArrayList<>();
        String before = text.substring(0, seq.get(0).start());
        String body = stripTrailing(before);
        separators.add(before.substring(body.length()));
        List<String> contents = new ArrayList<>();
        for (int k = 0; k < seq.size(); k++) {
            int from = seq.get(k).end();
            int to = k + 1 < seq.size() ? seq.get(k + 1).start() : text.length();
            String raw = text.substring(from, to);
            String content = raw.strip();
            int lead = raw.indexOf(content.isEmpty() ? raw : content);
            separators.add(text.substring(seq.get(k).start(), from) + raw.substring(0, Math.max(lead, 0)));
            separators.add(raw.substring(Math.max(lead, 0) + content.length()));
            contents.add(content);
        }
        return new Choices(body, contents, style, separators);
    }

    /**
     * (1)~(5)가 보기인지 위치로 판단: 모두 짧고(문제 끝부분이라는 조건은 뒤쪽 (1)부터 찾는 것으로 충족),
     * 한 줄에 2개 이상 있거나, 한 줄에 하나씩이면 모두 한 줄짜리이고 문장으로 끝나지 않는다.
     */
    private static boolean looksLikeChoices(String text, List<Marker> seq, List<String> contents) {
        for (String c : contents) {
            if (c.isEmpty() || c.replaceAll("\\s", "").length() > PAREN_MAX_LENGTH || c.contains("\n\n")) {
                return false;
            }
        }
        String block = text.substring(seq.get(0).start());
        boolean twoOnALine = block.lines().anyMatch(line -> parenCount(line) >= 2);
        boolean onePerLine = contents.stream().noneMatch(c -> c.contains("\n") || SENTENCE_END.matcher(c).find());
        return twoOnALine || onePerLine;
    }

    private static int parenCount(String line) {
        Matcher m = Pattern.compile("\\([1-5]\\)").matcher(line);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** 번호 k의 기호 위치. 줄 처음이거나 앞이 공백일 때만 */
    private static List<Marker> markers(String text, int k, ChoiceStyle style, int from) {
        if (k > MAX_CHOICES) {
            String sign = style == ChoiceStyle.CIRCLED ? "⑥" : "(" + k + ")";
            int at = text.indexOf(sign, from);
            return at < 0 ? List.of() : List.of(new Marker(at, at + sign.length()));
        }
        String sign = style == ChoiceStyle.CIRCLED ? String.valueOf(CIRCLED.charAt(k - 1)) : "(" + k + ")";
        List<Marker> found = new ArrayList<>();
        int at = text.indexOf(sign, from);
        while (at >= 0) {
            if (at == 0 || Character.isWhitespace(text.charAt(at - 1))) {
                found.add(new Marker(at, at + sign.length()));
            }
            at = text.indexOf(sign, at + 1);
        }
        return found;
    }

    // ---------- <보기> 상자 ----------

    private record Bogi(String body, String header) {
    }

    /** 머리글 줄 다음이 ㄱ. 으로 시작하면 머리글을 떼고 본문 끝까지를 ::: bogi 구역으로 감싼다 */
    private static Bogi wrapBogi(String body) {
        String[] lines = body.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (!BOGI_HEADER.matcher(lines[i]).matches()) {
                continue;
            }
            int first = i + 1;
            while (first < lines.length && lines[first].isBlank()) {
                first++;
            }
            if (first >= lines.length || !BOGI_ITEM.matcher(lines[first]).find()) {
                continue;
            }
            String before = stripTrailing(String.join("\n", java.util.Arrays.copyOfRange(lines, 0, i)));
            String box = String.join("\n", java.util.Arrays.copyOfRange(lines, first, lines.length)).strip();
            String wrapped = (before.isEmpty() ? "" : before + "\n\n") + "::: bogi\n" + box + "\n:::";
            return new Bogi(wrapped, lines[i]);
        }
        return null;
    }

    private static String stripTrailing(String s) {
        int end = s.length();
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(0, end);
    }
}
