package com.mathworksheet.worksheet.manuscript;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.ChoiceSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.FigureSnapshot;
import com.mathworksheet.worksheet.domain.SpaceSize;

/**
 * 원고 조립(설계서 5장 7단계, docs/manuscript-format.md). 문제지 스냅샷을 Pandoc 원고(마크다운)로 바꾼다.
 * <p>
 * 본문 글자는 그대로 넣고, 붙이는 것은 구역 표시·번호·풀이 공간·이스케이프·그림 경로뿐이다(CLAUDE.md 절대 원칙 1).
 * 상태가 없는 순수 함수라 DB 없이 테스트한다.
 */
public class ManuscriptAssembler {

    private static final Pattern FIGURE_MARKER = Pattern.compile("\\[그림:([^\\]]+)]");
    private static final String[] CIRCLED = {"①", "②", "③", "④", "⑤"};

    /**
     * 문제지에 담긴 순서대로의 문항
     *
     * @param sectionTitle 유형 연습지: 이 문항 앞 회차 제목(예: "유사문제 1회"). 있으면 번호가 1부터 다시 시작한다. 없으면 null
     * @param typeLabel    유형 연습지: 문제 위 테두리 안 유형 이름. 없으면 null
     */
    public record Item(ProblemSnapshot snapshot, SpaceSize space, String sectionTitle, String typeLabel) {

        public Item(ProblemSnapshot snapshot, SpaceSize space) {
            this(snapshot, space, null, null);
        }

        boolean startsSection() {
            return sectionTitle != null && !sectionTitle.isBlank();
        }
    }

    /**
     * @param baseSpace   유형별 기본 풀이 공간(cm). 형식 설정에서 온다
     * @param columnWidth 단 너비(cm). 그림 크기(단 너비 대비 %)를 cm로 바꾼다(설계서 9장: Pandoc의 %는 페이지 기준이라 쓰지 않는다)
     */
    public record Layout(Function<ProblemType, BigDecimal> baseSpace, BigDecimal columnWidth) {
    }

    /**
     * @param markdown       원고
     * @param figureFiles    원고가 참조하는 그림: 원고 속 경로(images/…) → 이미지 저장소 상대 경로
     * @param unknownMarkers 본문에 표시는 있는데 그림 정보가 없는 것(설계서 9장 "누락 검사")
     * @param difficulty     난이도 정리 구역을 넣었으면 하·중·상 문항 수, 아니면 null. 있으면 생성 쪽이
     *                       {@link DifficultyBand#PATH}에 띠 그래프 그림({@code bandWidthCm} 너비)을 만들어 둬야 한다
     * @param bandWidthCm    띠 그래프 너비(cm)
     */
    public record Manuscript(String markdown, Map<String, String> figureFiles, Set<String> unknownMarkers,
                             DifficultyBand.Counts difficulty, BigDecimal bandWidthCm) {
    }

    public Manuscript assemble(List<Item> items, Layout layout) {
        Context ctx = new Context(layout);
        List<String> blocks = new ArrayList<>();
        DifficultyBand.Counts counts = null;
        BigDecimal bandWidth = bandWidth(layout);
        if (items.stream().anyMatch(item -> hasDifficulty(item.snapshot()))) {
            // 난이도가 있는 문제가 하나라도 있을 때만 넣는다(난이도가 없는 예전 문제지는 원고가 그대로다)
            counts = counts(items);
            blocks.add(difficulty(items, bandWidth));
        }
        int number = 1;
        int i = 0;
        while (i < items.size()) {
            ProblemSnapshot.GroupSnapshot group = items.get(i).snapshot().group();
            if (items.get(i).startsSection()) {
                // 유형 연습지의 회차 제목: 문항(또는 묶음) 앞에 두고 번호를 1부터 다시 매긴다
                blocks.add(section(items.get(i).sectionTitle()));
                number = 1;
            }
            if (group == null) {
                blocks.add(problem(items.get(i), number++, ctx));
                i++;
                continue;
            }
            // 같은 묶음이 이어진 구간을 하나의 group 구역으로 만든다
            int end = i;
            while (end < items.size() && items.get(end).snapshot().group() != null
                    && Objects.equals(items.get(end).snapshot().group().groupId(), group.groupId())) {
                if (end > i && items.get(end).startsSection()) {
                    throw new IllegalArgumentException("묶음 문제 중간에는 회차 제목을 넣을 수 없습니다");
                }
                end++;
            }
            int first = number;
            List<String> problems = new ArrayList<>();
            for (int k = i; k < end; k++) {
                problems.add(problem(items.get(k), number++, ctx));
            }
            int last = number - 1;
            String range = first == last ? String.valueOf(first) : first + "~" + last;
            blocks.add("::: {.group range=\"" + range + "\"}\n"
                    + text(group.stemMarkdown(), group.figures(), ctx) + "\n\n"
                    + String.join("\n\n", problems) + "\n:::");
            i = end;
        }
        return new Manuscript(String.join("\n\n", blocks) + "\n", ctx.figureFiles, ctx.unknownMarkers, counts, bandWidth);
    }

    /**
     * 문서 맨 앞 난이도 정리 구역(설계서 8장 "첫 쪽 난이도 정리"): 띠 그래프 그림 + 번호별 난이도 줄("번호 난이도").
     * 표 모양은 Lua 필터가 만든다. 난이도가 없는 문제는 "중"으로 본다.
     */
    private static String difficulty(List<Item> items, BigDecimal bandWidth) {
        List<String> lines = new ArrayList<>();
        int number = 1;
        for (Item item : items) {
            if (item.startsSection()) {
                number = 1;   // 회차마다 번호가 1부터(Lua 필터는 번호가 1로 돌아가면 표의 새 줄에서 시작한다)
            }
            lines.add(number++ + " " + level(item.snapshot()));
        }
        return "::: difficulty\n![](" + DifficultyBand.PATH + "){width=" + cm(bandWidth) + "}\n\n"
                + String.join("\n", lines) + "\n:::";
    }

    private static DifficultyBand.Counts counts(List<Item> items) {
        int[] n = new int[3];
        for (Item item : items) {
            n[DifficultyBand.LEVELS.indexOf(level(item.snapshot()))]++;
        }
        return new DifficultyBand.Counts(n[0], n[1], n[2]);
    }

    private static boolean hasDifficulty(ProblemSnapshot p) {
        return p.difficulty() != null && DifficultyBand.LEVELS.contains(p.difficulty().strip());
    }

    /** 하/중/상. 없거나 알 수 없는 값은 "중"(설계서 5장 B: 난이도가 없으면 중으로 본다) */
    static String level(ProblemSnapshot p) {
        return hasDifficulty(p) ? p.difficulty().strip() : "중";
    }

    /** 띠 그래프 너비: 단 너비의 93%(표 너비와 같은 비율, 0.1cm 단위) */
    private static BigDecimal bandWidth(Layout layout) {
        return layout.columnWidth().multiply(new BigDecimal("0.93")).setScale(1, RoundingMode.HALF_UP);
    }

    /** 회차 제목 구역(유형 연습지). 제목 글자는 문장 부호를 이스케이프해 한 줄로 넣는다 */
    private static String section(String title) {
        return "::: section\n" + ManuscriptEscaper.escapeLabel(title) + "\n:::";
    }

    private String problem(Item item, int number, Context ctx) {
        ProblemSnapshot p = item.snapshot();
        StringBuilder header = new StringBuilder("::: {.problem num=\"").append(number)
                .append("\" type=\"").append(p.type().manuscriptName())
                .append("\" space=\"").append(cm(ctx.layout.baseSpace().apply(p.type()).multiply(item.space().factor())))
                .append('"');
        if (!p.answerEntered() && p.source() != null && !p.source().isBlank()) {
            header.append(" source=\"").append(attribute(p.source())).append('"');
        }
        if (!p.answerEntered() && p.answerNote() != null && !p.answerNote().isBlank()) {
            header.append(" answer-note=\"").append(attribute(p.answerNote())).append('"');
        }
        if (p.variant()) {
            header.append(" variant=\"true\"");
        }
        header.append('}');

        List<String> parts = new ArrayList<>();
        if (item.typeLabel() != null && !item.typeLabel().isBlank()) {
            // 유형 이름(유형 연습지): 문제 구역 맨 앞. Lua 필터가 번호 줄 위(묶음 첫 문제면 공통 지문 위)에 테두리 글씨로 놓는다
            parts.add("::: typelabel\n" + ManuscriptEscaper.escapeLabel(item.typeLabel()) + "\n:::");
        }
        // 표시 보정이 있으면 그 글자로(저장 본문은 그대로, 설계서 8장). 역변환 비교는 이 원고와 Word를 비교한다
        String shown = p.displayMarkdown() != null ? p.displayMarkdown() : p.bodyMarkdown();
        ctx.sideMarker = sideFigure(shown, p, ctx.layout.columnWidth());
        parts.add(text(bogiBox(shown), p.figures(), ctx));
        ctx.sideMarker = null;
        if (imageChoices(p.choices())) {
            // 그림형 보기(설계서 9장): 보기 영역 전체가 그림 1장이고 ①~⑤ 번호·배치는 그림 속 원본 그대로다.
            // 번호 줄을 만들지 않고, 내용이 있는 보기(보통 1번의 [그림:…])만 그림으로 바꿔 넣는다.
            List<String> figures = new ArrayList<>();
            for (ChoiceSnapshot c : p.choices()) {
                if (c.contentMarkdown() != null && !c.contentMarkdown().isBlank()) {
                    figures.add(text(c.contentMarkdown(), p.figures(), ctx));
                }
            }
            parts.add("::: {.choices .image}\n" + String.join("\n\n", figures) + "\n:::");
        } else if (p.choices() != null && !p.choices().isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (ChoiceSnapshot c : p.choices()) {
                lines.add(CIRCLED[c.number() - 1] + " " + text(c.contentMarkdown(), p.figures(), ctx));
            }
            parts.add("::: choices\n" + String.join("\n", lines) + "\n:::");
        }
        if (p.answerEntered()) {
            parts.add("::: answer\n" + ManuscriptEscaper.escapeLines(answerMath(p.answer())) + "\n:::");
        }
        // 해설 요약·채점 기준: 정답지에만 나오고(학생용은 Lua 필터가 지운다) 역변환 비교 대상이 아니다
        if (p.explanationSummary() != null && !p.explanationSummary().isBlank()) {
            parts.add("::: explanation\n" + ManuscriptEscaper.escapeLines(trimLines(p.explanationSummary())) + "\n:::");
        }
        if (p.rubric() != null && !p.rubric().isBlank()) {
            parts.add("::: rubric\n" + ManuscriptEscaper.escapeLines(trimLines(p.rubric())) + "\n:::");
        }
        return header + "\n" + String.join("\n\n", parts) + "\n:::";
    }

    /**
     * 이스케이프 → 그림 표시 치환. 앞뒤 빈 줄만 걷고 줄 안의 글자는 그대로 둔다(본문·보기·공통 지문).
     * 줄 맨 앞 "(1)" 같은 번호 표시도 이스케이프해 Pandoc 번호 목록이 되어 글자가 사라지지 않게 한다(저장된 본문은 그대로).
     */
    private String text(String markdown, List<FigureSnapshot> figures, Context ctx) {
        String trimmed = markdown.replaceAll("^[\\r\\n]+|[\\r\\n]+$", "");
        String escaped = ManuscriptEscaper.escapeLines(trimmed);
        Matcher m = FIGURE_MARKER.matcher(escaped);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String marker = m.group(1);
            FigureSnapshot figure = figures == null ? null
                    : figures.stream().filter(f -> f.marker().equals(marker)).findFirst().orElse(null);
            if (figure == null) {
                ctx.unknownMarkers.add(marker);
                m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
                continue;
            }
            String path = "images/" + marker + extension(figure.filePath());
            ctx.figureFiles.put(path, figure.filePath());
            BigDecimal width = width(figure, ctx.layout.columnWidth());
            String side = marker.equals(ctx.sideMarker) ? " .side" : "";
            m.appendReplacement(out, Matcher.quoteReplacement("![](" + path + "){width=" + cm(width) + side + "}"));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static final Pattern BOGI_TITLE = Pattern.compile("^\\s*\\\\?<?\\s*보\\s*기\\s*\\\\?>?\\s*$");
    private static final Pattern BOGI_ITEM = Pattern.compile("^\\s*[ㄱ-ㅎᄀ-ᄒ]\\s*\\.");
    private static final Pattern FIGURE_LINE = Pattern.compile("^\\s*\\[그림:[^\\]]+]\\s*$");

    /**
     * 본문의 "보기" 줄과 이어지는 ㄱ.·ㄴ. 줄을 보기 상자 구역으로 감싼다(설계서 8장). 항목 글자는 그대로이고, "보기" 글자는 상자 제목이 대신한다.
     * ㄱ. 뒤에 항목이 하나 더 있을 때만이다. 이미 구역이 있으면 그대로 둔다.
     */
    static String bogiBox(String markdown) {
        if (markdown.contains(":::")) {
            return markdown;
        }
        String[] lines = markdown.split("\n", -1);
        for (int i = 0; i + 2 < lines.length; i++) {
            if (!BOGI_TITLE.matcher(lines[i]).matches() || !BOGI_ITEM.matcher(lines[i + 1]).find()) {
                continue;
            }
            int end = i + 1;
            int items = 0;
            while (end < lines.length && !lines[end].isBlank() && !FIGURE_LINE.matcher(lines[end]).matches()) {
                items += BOGI_ITEM.matcher(lines[end]).find() ? 1 : 0;
                end++;
            }
            if (items < 2) {
                return markdown;
            }
            String before = String.join("\n", java.util.Arrays.copyOfRange(lines, 0, i));
            String box = String.join("\n", java.util.Arrays.copyOfRange(lines, i + 1, end));
            String after = String.join("\n", java.util.Arrays.copyOfRange(lines, end, lines.length));
            return before + "\n\n::: bogi\n" + box + "\n:::" + (after.isBlank() ? "" : "\n\n" + after);
        }
        return markdown;
    }

    /** 오른쪽 그림으로 놓을 수 있는 그림 너비: 단 너비의 절반까지(글 칸이 너무 좁아지지 않게) */
    private static final BigDecimal SIDE_FIGURE_RATIO = new BigDecimal("0.5");

    /**
     * 오른쪽에 놓을 그림 이름(설계서 8장). 본문에 "오른쪽"이 있고 그림이 하나이며 인쇄 너비가 단 너비의 절반 이하일 때만. 아니면 null.
     * 인쇄 너비가 없는 예전 그림과 저장된 문제지는 모양을 바꾸지 않는다.
     */
    static String sideFigure(String body, ProblemSnapshot p, BigDecimal column) {
        if (!body.contains("오른쪽") || p.figures() == null || p.figures().size() != 1 || imageChoices(p.choices())) {
            return null;
        }
        FigureSnapshot figure = p.figures().getFirst();
        boolean fits = figure.widthCm() != null && BigDecimal.valueOf(figure.widthCm()).compareTo(column.multiply(SIDE_FIGURE_RATIO)) <= 0;
        return fits && body.contains("[그림:" + figure.marker() + "]") ? figure.marker() : null;
    }

    /** 그림이 차지할 수 있는 단 너비 비율(설계서 9장) */
    private static final BigDecimal MAX_FIGURE_RATIO = new BigDecimal("0.8");

    /** 인쇄 너비가 있으면 그 크기(단 너비의 80%까지), 없으면 단 너비 대비 %. 0.1cm 단위 */
    private static BigDecimal width(FigureSnapshot figure, BigDecimal column) {
        if (figure.widthCm() != null) {
            return BigDecimal.valueOf(figure.widthCm()).min(column.multiply(MAX_FIGURE_RATIO)).setScale(1, RoundingMode.HALF_UP);
        }
        return column.multiply(BigDecimal.valueOf(figure.displayWidth())).divide(BigDecimal.valueOf(100), 1, RoundingMode.HALF_UP);
    }

    /** 정답 줄 맨 앞 하위 문항 번호("(1) ", "1) ", "1. ", "⑴ ", "① ")와 나머지 */
    private static final Pattern ANSWER_LINE = Pattern.compile(
            "^(\\s*(?:\\(\\d+\\)|\\d+\\)|\\d+\\.|[\\u2474-\\u2487]|[\\u2460-\\u2473])\\s+)?(.*?)(\\s*)$");
    private static final Pattern LATEX_SIGN = Pattern.compile("[\\\\^_{}]");

    /**
     * 정답지 정답 중 수식 표시 {@code \( \)} 없이 LaTeX만 저장된 줄(예: "72^{\circ}", "20 \text { (개) }")을 원고에서만
     * {@code \( \)}로 감싼다. 저장된 정답은 그대로다(화면 frontend/src/preview/render.ts answerForDisplay와 같은 규칙을 줄마다 적용).
     * 줄에 {@code \(}가 이미 있거나 {@code \ ^ _ { }}가 하나도 없으면 그대로 둔다. 하위 문항 번호("(1) ")는 수식 밖에 둔다.
     */
    static String answerMath(String answer) {
        String[] lines = answer.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.contains("\\(") || line.contains("\\[") || !LATEX_SIGN.matcher(line).find()) {
                continue;
            }
            Matcher m = ANSWER_LINE.matcher(line);
            if (!m.matches() || m.group(2).isEmpty() || !LATEX_SIGN.matcher(m.group(2)).find()) {
                continue;
            }
            String marker = m.group(1) == null ? "" : m.group(1);
            lines[i] = marker + "\\(" + m.group(2) + "\\)" + m.group(3);
        }
        return String.join("\n", lines);
    }

    /** 앞뒤 빈 줄만 걷는다(줄 안 글자는 그대로) */
    private static String trimLines(String text) {
        return text.replaceAll("^[\\r\\n]+|[\\r\\n]+$", "");
    }

    /** 보기가 있고 모두 그림형이면 그림형 보기 문제다 */
    static boolean imageChoices(List<ChoiceSnapshot> choices) {
        return choices != null && !choices.isEmpty() && choices.stream().allMatch(ChoiceSnapshot::imageType);
    }

    private static String cm(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString() + "cm";
    }

    private static String attribute(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String extension(String filePath) {
        int dot = filePath.lastIndexOf('.');
        return dot < 0 ? ".png" : filePath.substring(dot);
    }

    private static final class Context {
        final Layout layout;
        final Map<String, String> figureFiles = new LinkedHashMap<>();
        final Set<String> unknownMarkers = new LinkedHashSet<>();
        /** 지금 조립하는 본문에서 오른쪽에 놓을 그림 이름 */
        String sideMarker;

        Context(Layout layout) {
            this.layout = layout;
        }
    }
}
