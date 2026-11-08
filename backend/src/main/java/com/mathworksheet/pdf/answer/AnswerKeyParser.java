package com.mathworksheet.pdf.answer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;

/**
 * 정답지 Mathpix 줄 데이터를 "구역 머리(이름 + 교과서 쪽 범위) 아래 번호별 답"으로 읽는다(설계서 5장 A-6).
 * <p>
 * 실물 3곳 모두 머리 모양이 "이름 + 쪽 범위"다: "문제 / 수학 역량 기르기 190쪽~196쪽"(출판사 B), "동위각과 엇각 168~171쪽"(출판사 C),
 * "6.6 부채꼴의 호의 길이와 넓이 P. 200"(출판사 A). 쪽 범위가 따로 한 줄로 오면 바로 앞 제목 줄이 이름이다.
 * <p>
 * Mathpix가 번호와 답을 붙이는 일이 잦다("문제 59 cm", "0220", "1159"). 다음에 올 번호로 시작하는 붙은 숫자는
 * 같은 자리의 글자 층이 띄어 쓴 것("02 20")을 보고 경계만 다시 나눈다(답 글자는 그대로, 설계서 14장 결정).
 * 확인하지 못하면 확인 필요로 남긴다.
 */
public final class AnswerKeyParser {

    public record PageInput(MathpixPage mathpix, PageText text) {
    }

    /** "190쪽~196쪽", "168~171쪽", "204쪽", "P. 200" */
    static final Pattern PAGE_REF = Pattern.compile(
            "(\\d{1,3})\\s*(?:쪽)?\\s*[~∼～\\-]\\s*(\\d{1,3})\\s*쪽|(\\d{1,3})\\s*쪽|P\\.\\s*(\\d{1,3})(?:\\s*[~∼～\\-]\\s*(\\d{1,3}))?");
    /** 번호(+ 공백 + 답). 붙은 번호는 뒤에 단위가 바로 올 수 있다("04110°") — 그때는 붙은 번호로만 읽는다 */
    static final Pattern ENTRY = Pattern.compile("^(문\\s*제\\s*)?(\\d{1,5})(?:\\s+(.*)|([^\\s\\d].*))?$", Pattern.DOTALL);
    /** 번호가 수식 안으로 들어간 경우: "문제 \(6 \angle x=…\)", "\(245^{\circ}+…"(2번 45°), "\(9(\) 옆면인…"(9번) */
    static final Pattern ENTRY_IN_MATH = Pattern.compile("^(문\\s*제\\s*)?\\\\\\(\\s*(\\d{1,5})(?![.,]\\d)\\s*(.*)$", Pattern.DOTALL);
    static final Pattern RUBRIC = Pattern.compile("(평가|채점)\\s*기준");

    private AnswerKeyParser() {
    }

    private static final class Head {
        String raw;
        String name;
        int from;
        Integer to;
        int lastNumber;
        String lastLabel;
        boolean explicit;
        int series;
        /** 쪽 범위가 적힌 바깥 머리 안에 낀 한 쪽 머리(활동 상자)면 그 바깥 머리 */
        Head outer;
    }

    private static final class Draft {
        Head head;
        int number;
        String label;
        boolean labeled;
        StringBuilder text = new StringBuilder();
        int lines;
        int series;
        String rubric;
        int page;
        List<String> issues = new ArrayList<>();
    }

    public static List<AnswerEntry> parse(List<PageInput> pages) {
        List<Draft> done = new ArrayList<>();
        List<Head> heads = new ArrayList<>();
        Head head = null;
        Draft open = null;
        String lastTitle = null;

        for (PageInput in : pages) {
            MathpixPage page = in.mathpix();
            Map<String, Line> byId = page.byId();
            int bodyFont = bodyFont(page);
            for (int i = 0; i < page.lines().size(); i++) {
                Line line = page.lines().get(i);
                String t = line.text().strip();
                // 풀이 옆 채점 단계 표시("3", "\\(\\cdots 1\\)", "…")는 문제 번호도 답 글자도 아니다
                if (line.is("equation_number")) {
                    continue;
                }
                if (line.is("page_info") || page.ancestor(line, "page_info", byId) != null || t.isEmpty()
                        || line.is("simple_cell") || line.is("complex_cell") || page.ancestor(line, "table", byId) != null
                        && !line.is("table")) {
                    continue;
                }
                // 표: 채점 기준 표면 열린 답에 붙인다
                if (line.is("table")) {
                    if (open != null && RUBRIC.matcher(t).find()) {
                        open.rubric = open.rubric == null ? t : open.rubric + "\n" + t;
                    } else if (open != null) {
                        add(open, t, line);
                    }
                    continue;
                }
                boolean big = line.fontSize() != null && bodyFont > 0 && line.fontSize() >= bodyFont * 1.5;

                // 구역 이름과 쪽 참조가 두 줄로 나뉜 머리("수학 역량 기르기" + 이어지는 "194쪽"): 한 줄로 본다
                if (i + 1 < page.lines().size() && !ENTRY_START.matcher(t).matches()) {
                    Line next = page.lines().get(i + 1);
                    String nt = next.text().strip();
                    Matcher nref = PAGE_REF.matcher(key(nt));
                    if ((next.isContinuation() || sameRow(line, next)) && nref.find() && nref.start() == 0
                            && key(nt).substring(nref.end()).strip().isEmpty()) {
                        t = t + " " + nt;
                        i++;
                    }
                }
                // 머리·구역 찾기는 전각 부호를 반각으로 바꾼 비교용 글자로 한다("P． 183", "－스스로 해결하기"). 답 글자는 t 그대로
                String k = key(t);
                // 구역 머리: 쪽 참조가 줄 끝에 있거나 혼자 있다
                Matcher ref = PAGE_REF.matcher(k);
                if (ref.find() && k.substring(ref.end()).strip().isEmpty() && !ENTRY_START.matcher(k).matches()) {
                    String name = k.substring(0, ref.start()).replaceAll("[-•\\s]+$", "").replaceFirst("^[-•\\s]+", "").strip();
                    if (name.isEmpty() || name.matches("\\\\section\\*\\{.*")) {
                        name = lastTitle == null ? "" : lastTitle;
                    }
                    Head h = new Head();
                    h.raw = k;
                    h.name = name.replaceAll("^\\\\section\\*\\{|}$", "").strip();
                    h.from = Integer.parseInt(ref.group(1) != null ? ref.group(1) : ref.group(3) != null ? ref.group(3) : ref.group(4));
                    String to = ref.group(2) != null ? ref.group(2) : ref.group(5);
                    h.explicit = to != null;
                    h.to = to == null ? null : Integer.parseInt(to);
                    Head enclosing = head != null && head.outer != null ? head.outer : head;
                    if (!h.explicit && enclosing != null && enclosing.explicit && enclosing.lastNumber > 0
                            && h.from >= enclosing.from && h.from <= enclosing.to) {
                        h.outer = enclosing;
                    }
                    heads.add(h);
                    head = h;
                    open = close(open, done);
                    continue;
                }
                // 제목 줄(소단원·구역 이름): 다음 쪽 참조 줄의 이름이 되거나, 쪽 없는 구역 머리가 된다
                Line parent = line.parentId() == null ? null : byId.get(line.parentId());
                boolean inTitle = parent != null && parent.is("section_header") && !t.matches("\\d{1,2}") && !PAGE_REF.matcher(k).find();
                if (line.is("section_header") || inTitle || big && !t.matches("\\d{1,2}")) {
                    lastTitle = k;
                    open = close(open, done);
                    continue;
                }
                if (big) {
                    // 큰 글씨 숫자는 소단원 번호다(실물: 출판사 C "2" 위치 관계)
                    continue;
                }
                if (!line.isContinuation() && SUBHEAD.matcher(k).matches() && head != null) {
                    // "- 스스로 해결하기"처럼 쪽 없는 구역 머리: 앞 머리의 쪽을 물려받는다
                    Head h = new Head();
                    h.raw = k;
                    h.name = k.replaceFirst("^[-•\\s]+", "").strip();
                    h.from = head.from;
                    h.to = head.to;
                    heads.add(h);
                    head = h;
                    open = close(open, done);
                    continue;
                }

                // 바깥 목록 번호("01" 다음 "02")가 이어지면 낀 상자가 끝나고 바깥 머리로 돌아간다
                if (head != null && head.outer != null && head.outer.lastLabel != null && head.outer.lastLabel.startsWith("0")
                        && (t + " ").startsWith(pad(head.outer.lastNumber + 1, head.outer.lastLabel) + " ")) {
                    head = head.outer;
                }
                if (head != null) {
                    Draft d = entry(line, t, head, in.text(), page, open);
                    if (d != null) {
                        open = close(open, done);
                        // 빠른 정답 칸에서 한 줄에 답 둘이 이어진 경우("65° 5 25°"): 다음 번호에서 나눈다
                        for (Draft next = splitRow(d, in.text(), page, line); next != null; next = splitRow(d, in.text(), page, line)) {
                            done.add(d);
                            d = next;
                        }
                        open = d;
                        continue;
                    }
                }
                if (open != null) {
                    add(open, t, line);
                }
            }
        }
        close(open, done);

        // 한 쪽만 적힌 머리는 다음 머리(더 뒤 쪽) 앞까지
        for (int k = 0; k < heads.size(); k++) {
            Head h = heads.get(k);
            if (h.to == null) {
                // 뒤에 더 뒤 쪽의 머리가 있으면 그 앞 쪽까지(소단원 하나가 여러 쪽: 출판사 A "P. 200" 다음 "P. 206")
                int next = Integer.MAX_VALUE;
                for (int j = k + 1; j < heads.size(); j++) {
                    if (heads.get(j).from > h.from) {
                        next = heads.get(j).from;
                        break;
                    }
                }
                h.to = Math.max(h.from + OPEN_RANGE, next == Integer.MAX_VALUE ? h.from : next - 1);
            }
        }
        List<AnswerEntry> out = new ArrayList<>();
        for (Draft d : done) {
            String text = d.text.toString().strip();
            boolean quick = d.lines <= 1 && text.length() <= 40 && !text.contains("따라서");
            out.add(new AnswerEntry(d.head.raw, d.head.name, d.head.from, d.head.to, d.head.explicit, d.series, d.number,
                    d.label, d.labeled, text, quick, d.rubric, d.page, List.copyOf(d.issues)));
        }
        return out;
    }

    /** 한 쪽만 적힌 머리가 덮는다고 보는 쪽 수(두 쪽 펼침 + 여유). 가장 가까운 머리를 고르는 일은 AnswerMatcher가 한다 */
    static final int OPEN_RANGE = 3;
    static final Pattern ENTRY_START = Pattern.compile("^(문\\s*제\\s*)?\\d{1,2}\\s+\\S.*");
    static final Pattern SUBHEAD = Pattern.compile("^[-•]\\s*\\S.{0,18}$");

    /** 이 줄이 답 하나의 시작이면 만든다. 붙은 번호는 글자 층으로 확인해 나눈다 */
    static Draft entry(Line line, String t, Head head, PageText text, MathpixPage page, Draft open) {
        // 같은 줄 옆칸(빠른 정답 칸 "4 65°  5 25°"): 앞 답이 짧고, 다음 번호로 시작하고, 글자 층에 그 번호가 따로 있을 때만
        boolean beside = line.isContinuation() && !line.subtype().equals("continues_line_newline");
        if (beside) {
            String next = String.valueOf(head.lastNumber + 1);
            String nextLabel = pad(head.lastNumber + 1, head.lastLabel);
            String num = t.startsWith(nextLabel) ? nextLabel : t.startsWith(next) ? next : null;
            if (open == null || open.lines > 1 || open.text.length() > 40 || num == null || !confirmed(text, page, line, num)) {
                return null;
            }
        }
        Matcher m = ENTRY.matcher(t);
        Matcher math = ENTRY_IN_MATH.matcher(t);
        boolean inMath = !m.matches() && math.matches();
        if (!m.matches() && !inMath) {
            return null;
        }
        Matcher g = inMath ? math : m;
        boolean labeled = g.group(1) != null;
        String digits = g.group(2);
        String rest = g.group(3) == null ? "" : g.group(3).strip();
        String glued = !inMath && g.group(4) != null ? g.group(4) : null;
        int expected = head.lastNumber + 1;
        String expectedLabel = pad(expected, head.lastLabel);
        Draft d = new Draft();
        d.head = head;
        d.labeled = labeled;
        d.page = page.page();

        int number;
        String answer;
        String plainNumber = String.valueOf(expected);
        // 그대로 읽는 번호: 두 자리 이하이고 앞 번호에서 크게 뛰지 않는다
        int value = Integer.parseInt(digits);
        boolean plain = digits.length() <= 2 && (value <= head.lastNumber + 5 || value <= head.lastNumber + 10 && rest.length() >= 10);
        // 붙은 번호: 다음에 올 번호("02" 또는 "2")로 시작하는 더 긴 숫자
        String merged = digits.length() > expectedLabel.length() && digits.startsWith(expectedLabel) ? expectedLabel
                : digits.length() > plainNumber.length() && digits.startsWith(plainNumber) ? plainNumber : null;
        if (inMath && plain && value != expected || glued != null) {
            plain = false;
        }
        if (beside && plain && value != expected) {
            plain = false;
        }
        if (plain) {
            number = Integer.parseInt(digits);
            answer = rest;
        } else if (merged != null) {
            number = expected;
            answer = glued != null ? digits.substring(merged.length()) + glued
                    : (digits.substring(merged.length()) + (rest.isEmpty() ? "" : " " + rest)).strip();
            if (!confirmed(text, page, line, merged)) {
                d.issues.add("번호와 답이 붙어 있어 경계를 추정함(\"" + digits + "\" → " + merged + " / "
                        + digits.substring(merged.length()) + ")");
            }
        } else {
            return null;
        }
        if (inMath) {
            answer = "\\(" + answer;
        }
        if (number <= head.lastNumber) {
            head.series++;
        }
        d.series = head.series;
        d.number = number;
        d.label = (labeled ? "문제 " : "") + (plain ? digits : merged);
        if (!answer.isEmpty()) {
            d.text.append(answer);
            d.lines = 1;
        }
        head.lastNumber = number;
        head.lastLabel = d.label.replace("문제 ", "");
        return d;
    }

    /** 구조 찾기용 비교 글자: 전각 부호·숫자를 반각으로(NFKC). 저장하는 답 글자에는 쓰지 않는다 */
    static String key(String t) {
        return java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFKC);
    }

    /** 두 줄이 같은 높이에 있는가(세로 가운데 차이가 줄 높이의 절반 이하) */
    static boolean sameRow(Line a, Line b) {
        double ca = a.region().y() + a.region().height() / 2.0;
        double cb = b.region().y() + b.region().height() / 2.0;
        return Math.abs(ca - cb) <= Math.max(a.region().height(), b.region().height()) * 0.5;
    }

    /** 짧은 한 줄 답 안에 " 다음번호 " 가 있고 글자 층에도 그 번호가 따로 있으면 거기서 나눈다. 앞 답은 d에 남는다 */
    static Draft splitRow(Draft d, PageText text, MathpixPage page, Line line) {
        String s = d.text.toString();
        if (d.lines != 1 || s.length() > 40 || s.contains("\\(") || s.contains("따라서")) {
            return null;
        }
        String label = pad(d.number + 1, d.label.replace("문제 ", ""));
        Matcher m = Pattern.compile("(?<=\\S)\\s+" + Pattern.quote(label) + "\\s+(?=\\S)").matcher(s);
        if (!m.find() || !confirmed(text, page, line, label)) {
            return null;
        }
        Draft n = new Draft();
        n.head = d.head;
        n.labeled = d.labeled;
        n.page = d.page;
        n.series = d.series;
        n.number = d.number + 1;
        n.label = (d.labeled ? "문제 " : "") + label;
        n.text.append(s.substring(m.end()));
        n.lines = 1;
        d.text.setLength(0);
        d.text.append(s, 0, m.start());
        d.head.lastNumber = n.number;
        d.head.lastLabel = label;
        return n;
    }

    /** 같은 자리 글자 층이 "번호 + 공백"으로 시작하는지(숫자는 글자 층이 깨진 책에서도 살아 있다) */
    static boolean confirmed(PageText text, MathpixPage page, Line line, String number) {
        if (text == null || page.width() == 0) {
            return false;
        }
        double s = text.width() / page.width();
        Region r = line.region();
        Pattern p = Pattern.compile("(^|\\s)(문\\s*제\\s*)?" + Pattern.quote(number) + "\\s+\\S");
        for (TextLine tl : text.lines()) {
            if (tl.x() < (r.x() + r.width()) * s && tl.right() > r.x() * s && tl.y() < (r.y() + r.height()) * s
                    && tl.bottom() > r.y() * s && p.matcher(tl.text()).find()) {
                return true;
            }
        }
        return false;
    }

    /** 앞 번호가 "01"처럼 0을 채운 두 자리면 다음 번호도 그렇게 쓴다 */
    private static String pad(int n, String previous) {
        return previous != null && previous.length() == 2 && previous.startsWith("0") ? String.format("%02d", n) : String.valueOf(n);
    }

    private static void add(Draft d, String t, Line line) {
        String joiner = d.text.isEmpty() ? "" : line.subtype().equals("continues_line_space") ? " "
                : line.subtype().equals("continues_line_no_space") ? "" : "\n";
        d.text.append(joiner).append(t);
        d.lines++;
    }

    private static Draft close(Draft open, List<Draft> done) {
        if (open != null) {
            done.add(open);
        }
        return null;
    }

    static int bodyFont(MathpixPage page) {
        List<Integer> sizes = page.lines().stream().filter(l -> l.is("text") && l.fontSize() != null && l.hasText())
                .map(Line::fontSize).sorted().toList();
        return sizes.isEmpty() ? 0 : sizes.get(sizes.size() / 2);
    }
}
