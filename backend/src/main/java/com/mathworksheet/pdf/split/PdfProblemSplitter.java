package com.mathworksheet.pdf.split;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem.Figure;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;
import com.mathworksheet.pdf.split.SectionRules.Kind;

/**
 * Mathpix PDF 줄 데이터로 문제를 자동으로 나눈다(설계서 5장 A-4). 사람이 경계를 확정하지 않으므로 애매한 곳은 사유를 남긴다.
 * <ul>
 *   <li>구역: 구역 머리(제목)로 소단원·연습 구역·활동 구역을 구분한다({@link SectionRules}). 활동 구역은 뺀다.</li>
 *   <li>"문제 N" 표시 문제(본문): 그 문단과 바로 뒤의 하위 문항·보기·그림까지. 뒤따르는 개념 설명이 붙지 않게 한다.</li>
 *   <li>연습 구역의 번호 문제: 다음 번호나 구역 머리까지.</li>
 *   <li>{@code [n~m]} 뒤가 "풀이 과정을 쓰시오"면 서술형 지시, 아니면 공통 지문 묶음.</li>
 *   <li>꼬리말·날개 설명({@code page_info}, {@code margin_note})은 뺀다. 난이도 점은 가장 가까운 문제에 붙인다.</li>
 *   <li>Mathpix는 ①과 ⑴을 모두 (1)로 바꾼다. 본문은 그대로 두고, 같은 자리의 글자 층 기호로 종류만 판정한다.</li>
 * </ul>
 * 본문은 Mathpix 줄 글자를 이어 붙이기만 한다(CLAUDE.md 절대 원칙 1). 이어 붙이는 기준: 같은 문단의 다음 줄은 공백 하나
 * (continues_line_space) 또는 바로(continues_line_no_space), 새 문단·수식 줄은 줄바꿈.
 */
public final class PdfProblemSplitter {

    /** 한 쪽의 입력. text는 글자 층(없으면 null), printed는 인쇄 쪽 번호(모르면 null) */
    public record PageInput(MathpixPage mathpix, PageText text, Integer printed) {
    }

    public record Section(String name, Kind kind, int page, int problems) {
    }

    public record Result(List<ExtractedProblem> problems, List<Section> sections, List<String> issues) {
    }

    static final Pattern LABELED = Pattern.compile("^문\\s*제\\s*(\\d{1,2})(?!\\d)\\s*(.*)$", Pattern.DOTALL);
    static final Pattern LABEL_ONLY = Pattern.compile("^문\\s*제$");
    /** 여백의 문제 표시: "문제", "문제 03", "열린 문제 05"(번호는 같은 줄의 다음 칸에 있을 수 있다) */
    static final Pattern ANCHOR = Pattern.compile("^(?:열린\\s*)?문\\s*제(?:\\s*(\\d{1,2}))?$");
    /** 대·중단원 제목("V. 평면도형과 입체도형", "1. 평면도형의 성질"): 구역을 바꾸지 않는다. "6.3"처럼 차시 번호는 아니다 */
    static final Pattern UNIT_TITLE = Pattern.compile("^(?:[IVXⅠ-Ⅹ]+|\\d{1,2})\\s*[.\\-]\\s*(?!\\d)\\S");
    /** 교과 역량·표시(본문 앞에 붙는 짧은 글): 본문이 아니다 */
    static final Pattern BADGE = Pattern.compile("^(추론|의사소통|창의|창의\\s*융합|문제\\s*해결|정보\\s*처리|태도\\s*및\\s*실천|열린|초등|중[1-3]|서[술슬]\\s*형|과정을\\s*다지는\\s*문제)$");
    static final Pattern NUMBER = Pattern.compile("^(\\d{1,2})(?![\\d.,])(?:\\s+(.*))?$", Pattern.DOTALL);
    static final Pattern RANGE = Pattern.compile("^\\[\\s*(\\d{1,2})\\s*[~∼～\\-]\\s*(\\d{1,2})\\s*]\\s*(.*)$", Pattern.DOTALL);
    static final Pattern ESSAY = Pattern.compile("풀이\\s*과정을\\s*(자세히\\s*)?(쓰|서술)");
    static final Pattern DOTS = Pattern.compile("^[●○◯◉]{3,5}$");
    static final Pattern ITEM = Pattern.compile("^\\(([1-9])\\)");
    /** 문제 말투 */
    static final Pattern QUESTION = Pattern.compile("시오|\\?|것은|인가|하여라|구하|고르|쓰시|말하");
    /** 본문 첫 글자로 그럴듯한 것: 한글·영문·수식·괄호·따옴표 */
    static final Pattern BODY_START = Pattern.compile("^[가-힣A-Za-z\\\\(\\[‘'“\"<]");
    static final Set<String> CONTAINERS = Set.of("column", "list_item", "multiple_choice_block", "multiple_choice_option",
            "form_field", "section_header", "table", "simple_cell", "complex_cell");

    private final SectionRules rules;

    public PdfProblemSplitter(SectionRules rules) {
        this.rules = rules;
    }

    private enum Mode { NONE, PARAGRAPH, UNTIL_NEXT }

    /** 나누는 중인 문제 */
    private static final class Draft {
        String lesson;
        String section;
        int number;
        String label;
        int page;
        Integer printed;
        StringBuilder body = new StringBuilder();
        List<Figure> figures = new ArrayList<>();
        Set<Integer> pages = new LinkedHashSet<>();
        List<Line> lines = new ArrayList<>();
        Map<Line, Integer> linePage = new LinkedHashMap<>();
        Region start;
        String difficulty;
        boolean essay;
        String group;
        double minConfidence = 1;
        List<String> issues = new ArrayList<>();
        boolean awaitingBody;
        Integer column;
        /** 이 문제가 속한 구역 칸(같은 이름 구역이 여러 번 나와도 구별) */
        int block;
        List<String> badges = new ArrayList<>();
        List<String> pendingFigures = new ArrayList<>();
    }

    public Result split(List<PageInput> inputs) {
        List<Draft> done = new ArrayList<>();
        List<Section> sections = new ArrayList<>();
        List<String> issues = new ArrayList<>();

        String lesson = null;
        String section = null;
        Kind kind = Kind.LESSON;
        Draft open = null;
        Mode mode = Mode.NONE;
        int lastNumber = 0;
        int[] essayRange = null;
        String groupRange = null;
        boolean pendingLabel = false;
        int block = 0;
        Map<Integer, List<Region>> dotsByPage = new LinkedHashMap<>();
        Map<Region, String> dotText = new LinkedHashMap<>();
        Map<Region, Integer> dotColumns = new LinkedHashMap<>();

        for (PageInput in : inputs) {
            MathpixPage page = in.mathpix();
            Map<String, Line> byId = page.byId();
            int bodyFont = bodyFont(page);
            int figureNo = 0;
            List<Anchor> anchors = anchors(page);
            Set<String> anchorParts = new java.util.HashSet<>();
            anchors.forEach(a -> anchorParts.addAll(a.parts()));
            boolean headerOnPage = false;
            Anchor pendingAnchor = null;
            // 활동 상자("핵심 역량" 등)는 그 쪽 안의 것이다. 쪽이 바뀌면 소단원 본문으로 돌아간다(실물: 출판사 C)
            if (kind == Kind.ACTIVITY) {
                kind = Kind.LESSON;
                section = lesson;
            }
            // 본문 문제(문제 N)는 쪽을 넘기지 않는다. 연습 문제는 다음 단·쪽으로 이어질 수 있다
            if (mode == Mode.PARAGRAPH && open != null) {
                open = close(open, done);
                mode = Mode.NONE;
            }
            for (int i = 0; i < page.lines().size(); i++) {
                Line line = page.lines().get(i);
                String t = line.text().strip();

                if (anchorParts.contains(line.id())) {
                    // 같은 줄 높이로 짝을 못 찾으면 표시 바로 다음 문단을 쓴다
                    for (Anchor a : anchors) {
                        if (!a.used()[0] && a.parts().getLast().equals(line.id())) {
                            pendingAnchor = a;
                        }
                    }
                    continue;
                }
                // 꼬리말·날개 설명은 뺀다. 그 안의 난이도 점은 기억한다
                boolean outside = line.is("page_info") || page.ancestor(line, "page_info", byId) != null
                        || page.ancestor(line, "margin_note", byId) != null;
                if (DOTS.matcher(t).matches()) {
                    dotsByPage.computeIfAbsent(page.page(), k -> new ArrayList<>()).add(line.region());
                    dotText.put(line.region(), t);
                    dotColumns.put(line.region(), line.column());
                    continue;
                }
                if (outside) {
                    // 쪽 맨 위의 구역 이름이 page_info로 올 때가 있다(실물: 출판사 C "중단원 마무리", "기초 문제")
                    if (line.is("page_info") && line.region().y() < page.height() * TOP_ZONE && !t.isEmpty()
                            && t.length() <= 20 && rules.kind(t) != Kind.LESSON) {
                        section = t;
                        kind = rules.kind(t);
                        block++;
                        sections.add(new Section(t, kind, page.page(), 0));
                        open = close(open, done);
                        mode = Mode.NONE;
                        lastNumber = 0;
                        essayRange = null;
                        groupRange = null;
                    }
                    continue;
                }
                boolean figure = line.type().startsWith("diagram") || line.is("chart");
                if (!figure && t.isEmpty()) {
                    continue;
                }

                // 제목 칸(section_header) 안의 글자 줄: 첫 줄은 구역 머리, 이어지는 줄은 이름에 붙인다.
                // 번호로 시작하는 칸(출판사 A 문제 번호 칸: 번호 + 난이도 점 + "서술형")은 제목이 아니다
                Line container = line.parentId() == null ? null : byId.get(line.parentId());
                if (!figure && container != null && container.is("section_header") && !numberBox(container, page)) {
                    if (UNIT_TITLE.matcher(t).find()) {
                        unitTitle(open, done);
                        lesson = t;
                        headerOnPage = true;
                        block++;
                        lastNumber = 0;
                        open = null;
                        mode = Mode.NONE;
                        continue;
                    }
                    if (line.isContinuation() && sections.isEmpty()) {
                        continue;
                    }
                    if (line.isContinuation() && section != null && !sections.isEmpty()) {
                        section = section + " " + t;
                        Section last = sections.removeLast();
                        sections.add(new Section(section, rules.kind(section), last.page(), 0));
                        kind = rules.kind(section);
                        continue;
                    }
                    if (!NUMBER.matcher(t).matches()) {
                        headerOnPage = true;
                        Kind k = rules.kind(t);
                        if (k == Kind.LESSON && !t.endsWith("?")) {
                            lesson = t;
                        }
                        block++;
                        section = t;
                        kind = k;
                        sections.add(new Section(t, k, page.page(), 0));
                        open = close(open, done);
                        mode = Mode.NONE;
                        lastNumber = 0;
                        essayRange = null;
                        groupRange = null;
                        continue;
                    }
                }

                // 구역 머리
                if (!figure && UNIT_TITLE.matcher(t).find() && isHeader(line, t, page, byId, bodyFont, kind)) {
                    // 대·중단원 제목("2. 입체도형의 성질"): 구역 종류는 그대로 두고 번호 묶음만 새로 시작한다
                    unitTitle(open, done);
                    lesson = t;
                    headerOnPage = true;
                    block++;
                    lastNumber = 0;
                    open = null;
                    mode = Mode.NONE;
                    continue;
                }
                if (!figure && isHeader(line, t, page, byId, bodyFont, kind) && !UNIT_TITLE.matcher(t).find()) {
                    headerOnPage = true;
                    Kind k = rules.kind(t);
                    // "…무엇일까?" 같은 물음 제목은 소단원 이름이 아니다
                    if (k == Kind.LESSON && !t.endsWith("?")) {
                        lesson = t;
                    }
                    block++;
                    section = t;
                    kind = k;
                    sections.add(new Section(t, k, page.page(), 0));
                    open = close(open, done);
                    mode = Mode.NONE;
                    lastNumber = 0;
                    essayRange = null;
                    groupRange = null;
                    continue;
                }

                // 여백의 "문제 N" 표시와 같은 줄 높이의 문단 = 그 문제의 시작(표시가 본문보다 뒤에 읽혀도 된다)
                Anchor anchor = figure ? null : anchors.stream()
                        .filter(a -> !a.used[0] && a.region().x() < line.region().x() && rowOverlap(a.region(), line.region()))
                        .findFirst().orElse(null);
                if (anchor == null && pendingAnchor != null && !pendingAnchor.used()[0] && !figure) {
                    anchor = pendingAnchor;
                }
                if (anchor != null) {
                    pendingAnchor = null;
                }
                Start start;
                if (anchor != null) {
                    anchor.used[0] = true;
                    start = new Start(anchor.number(), "문제 " + anchor.label(), t, true, null);
                } else {
                    start = figure ? null : start(line, t, kind, lastNumber, bodyFont, pendingLabel, page, byId,
                            nextIsContinuation(page, i));
                }
                // 앞 쪽에서 이어진 연습 구역에서 제목 없이 번호가 1부터 다시 시작하면 다른 구역(활동 쪽 등)이다
                if (start != null && !start.labeled && start.range == null && !headerOnPage && start.number == 1
                        && lastNumber > 1 && kind == Kind.EXERCISE) {
                    kind = Kind.ACTIVITY;
                    open = close(open, done);
                    mode = Mode.NONE;
                    continue;
                }
                pendingLabel = !figure && LABEL_ONLY.matcher(t).matches();
                if (pendingLabel) {
                    continue;
                }
                if (start != null && start.range != null) {
                    Matcher r = start.range;
                    int from = Integer.parseInt(r.group(1));
                    int to = Integer.parseInt(r.group(2));
                    if (ESSAY.matcher(r.group(3)).find()) {
                        essayRange = new int[] {from, to};
                    } else {
                        groupRange = from + "~" + to;
                        // 공통 지문은 첫 하위 문제 본문 앞에 붙인다(묶음 처리는 3단계 저장 때)
                    }
                    continue;
                }
                if (start != null) {
                    open = close(open, done);
                    Draft d = new Draft();
                    d.lesson = lesson;
                    d.section = start.labeled ? "문제" : section;
                    d.number = start.number;
                    d.label = start.label;
                    d.page = page.page();
                    d.printed = in.printed();
                    d.start = line.region();
                    d.column = line.column();
                    d.block = block;
                    d.essay = essayRange != null && start.number >= essayRange[0] && start.number <= essayRange[1];
                    if (groupRange != null) {
                        String[] g = groupRange.split("~");
                        if (start.number >= Integer.parseInt(g[0]) && start.number <= Integer.parseInt(g[1])) {
                            d.group = groupRange;
                        }
                    }
                    lastNumber = start.labeled ? lastNumber : start.number;
                    d.awaitingBody = start.rest.isBlank();
                    if (!start.rest.isBlank()) {
                        append(d, start.rest, line, page.page(), true);
                    }
                    open = d;
                    mode = start.labeled && kind != Kind.EXERCISE ? Mode.PARAGRAPH : Mode.UNTIL_NEXT;
                    continue;
                }

                // 번호만 있는 줄 옆의 표시(추론, 서술형 등): 같은 줄 높이의 짧은 글, 또는 역량 표시 말은 본문이 아니다
                if (open != null && open.body.isEmpty() && open.start != null && !figure && t.length() <= 12
                        && (open.awaitingBody && sameRow(open.start, line.region()) || BADGE.matcher(t).matches())) {
                    open.badges.add(t);
                    if (t.matches(".*서[술슬]\\s*형.*")) {
                        open.essay = true;
                    }
                    continue;
                }

                // 문제 안의 줄
                if (open == null || mode == Mode.NONE || kind == Kind.ACTIVITY && mode != Mode.PARAGRAPH) {
                    continue;
                }
                if (container != null && container.is("section_header") && numberBox(container, page) && line.isContinuation()
                        && open.awaitingBody && t.length() > 12) {
                    // 번호 칸 안의 긴 이어지는 줄은 표시가 아니라 본문이다
                    append(open, t, line, page.page(), false);
                    continue;
                }
                if (mode == Mode.PARAGRAPH && !open.awaitingBody && endsParagraph(line, t, page, byId)) {
                    open = close(open, done);
                    mode = Mode.NONE;
                    continue;
                }
                if (open.awaitingBody && !line.isContinuation() && !figure) {
                    open.awaitingBody = false;
                }
                if (figure) {
                    String marker = "p" + page.page() + "_" + (++figureNo);
                    open.figures.add(new Figure(marker, page.page(), line.region()));
                    // 문장 한가운데에 그림 표시가 끼지 않게: 다음 줄이 같은 문단이면 문단이 끝난 뒤에 넣는다
                    open.pendingFigures.add(marker);
                    // 본문이 아직 없으면 첫 문단 뒤에 넣는다(그림이 줄 순서에서 먼저 읽힌 경우)
                    if (!nextIsContinuation(page, i) && !open.body.isEmpty()) {
                        flushFigures(open);
                    }
                    open.pages.add(page.page());
                } else {
                    if (!line.isContinuation() && !open.body.isEmpty()) {
                        flushFigures(open);
                    }
                    append(open, t, line, page.page(), false);
                }
            }
        }
        close(open, done);

        // 난이도 점: 같은 쪽에서 문제 시작 줄과 가장 가까운 것
        for (Map.Entry<Integer, List<Region>> e : dotsByPage.entrySet()) {
            for (Region dot : e.getValue()) {
                Draft best = null;
                double bestDist = Double.MAX_VALUE;
                for (Draft d : done) {
                    if (d.page != e.getKey() || d.start == null) {
                        continue;
                    }
                    // 같은 단·같은 높이를 먼저 본다(실물: 출판사 A는 번호 줄 오른쪽 끝, 출판사 B은 번호 위)
                    Integer dotColumn = dotColumns.get(dot);
                    double penalty = dotColumn != null && d.column != null && !dotColumn.equals(d.column) ? 100000 : 0;
                    double dist = penalty + Math.abs(center(d.start, false) - center(dot, false)) * 3
                            + Math.abs(center(d.start, true) - center(dot, true)) * 0.2;
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = d;
                    }
                }
                if (best != null && best.difficulty == null) {
                    best.difficulty = dotText.get(dot);
                }
            }
        }

        Map<Integer, PageText> texts = new LinkedHashMap<>();
        Map<Integer, MathpixPage> pagesByNumber = new LinkedHashMap<>();
        for (PageInput in : inputs) {
            texts.put(in.mathpix().page(), in.text());
            pagesByNumber.put(in.mathpix().page(), in.mathpix());
        }
        // 번호 이어짐: 같은 구역 칸 안에서 번호순으로 놓고 빠지거나 겹친 번호를 찾는다(2단 읽기 순서와 상관없이)
        Map<Integer, List<Draft>> byBlock = new LinkedHashMap<>();
        done.stream().filter(d -> !"문제".equals(d.section))
                .forEach(d -> byBlock.computeIfAbsent(d.block, k -> new ArrayList<>()).add(d));
        for (List<Draft> list : byBlock.values()) {
            list.sort(Comparator.comparingInt(d -> d.number));
            for (int k = 1; k < list.size(); k++) {
                int prev = list.get(k - 1).number;
                int cur = list.get(k).number;
                if (cur == prev) {
                    list.get(k).issues.add("같은 번호가 두 번 나옴(" + cur + ")");
                } else if (cur != prev + 1) {
                    list.get(k).issues.add("앞 번호가 빠짐(" + prev + " 다음 " + cur + ")");
                }
            }
        }

        List<ExtractedProblem> out = new ArrayList<>();
        for (Draft d : done) {
            if (ESSAY.matcher(d.body).find()) {
                d.essay = true;
            }
            if (d.body.toString().isBlank()) {
                d.issues.add("본문이 비어 있음");
            }
            if (d.pages.size() > 1) {
                d.issues.add("쪽을 넘어 이어짐(" + d.pages + ")");
            }
            Markers markers = markers(d, texts, pagesByNumber);
            if (markers.guessed() && markers.kind() != MarkerKind.NONE) {
                d.issues.add("보기·하위 문항 구분을 글자 층으로 확인하지 못함");
            }
            String difficulty = d.difficulty != null ? d.difficulty
                    : d.section != null && d.section.matches(".*(기초|기본|도전)\\s*문제.*") ? d.section.strip() : null;
            out.add(new ExtractedProblem(d.lesson, d.section, d.number, d.label, d.page, d.printed, d.body.toString().strip(),
                    markers, difficulty, d.essay, d.group, List.copyOf(d.figures), List.copyOf(d.pages), d.minConfidence,
                    List.copyOf(d.issues)));
        }
        // 구역별 문제 수
        List<Section> counted = new ArrayList<>();
        for (Section s : sections) {
            long n = out.stream().filter(p -> p.page() >= s.page() && s.name().equals(p.section())).count();
            counted.add(new Section(s.name(), s.kind(), s.page(), (int) n));
        }
        out.sort(Comparator.comparingInt(ExtractedProblem::page).thenComparing(p -> p.section() == null ? "" : p.section())
                .thenComparingInt(ExtractedProblem::number));
        return new Result(out, counted, issues);
    }

    private record Start(int number, String label, String rest, boolean labeled, Matcher range) {
    }

    private Start start(Line line, String t, Kind kind, int lastNumber, int bodyFont, boolean pendingLabel,
                        MathpixPage page, Map<String, Line> byId, boolean continues) {
        // "문제 N" 표시는 강한 단서라 활동 상자 안에서도 뽑는다
        Matcher m = LABELED.matcher(t);
        if (m.matches() && !line.isContinuation()) {
            return new Start(Integer.parseInt(m.group(1)), "문제 " + m.group(1), m.group(2), true, null);
        }
        if (pendingLabel && t.matches("\\d{1,2}")) {
            return new Start(Integer.parseInt(t), "문제 " + t, "", true, null);
        }
        if (kind == Kind.ACTIVITY) {
            return null;
        }
        if (kind != Kind.EXERCISE || line.isContinuation()) {
            return null;
        }
        Matcher r = RANGE.matcher(t);
        if (r.matches()) {
            return new Start(0, null, "", false, r);
        }
        Matcher n = NUMBER.matcher(t);
        if (!n.matches()) {
            return null;
        }
        int number = Integer.parseInt(n.group(1));
        String rest = n.group(2) == null ? "" : n.group(2).strip();
        if (rest.isEmpty()) {
            // 번호만 있는 줄: 큰 글씨이거나 묶음(문제 칸) 안의 첫 줄이어야 한다(쪽·표의 숫자와 구별)
            boolean big = line.fontSize() != null && bodyFont > 0 && line.fontSize() >= bodyFont * 1.25;
            boolean boxed = line.parentId() != null && byId.containsKey(line.parentId())
                    && Set.of("list_item", "section_header").contains(byId.get(line.parentId()).type());
            if (!big && !boxed && !line.is("section_header")) {
                return null;
            }
        } else if (!BODY_START.matcher(rest).find()) {
            return null;
        } else if (rest.length() < 12 && !continues && !QUESTION.matcher(rest).find()) {
            // "3 동위각과 엇각"처럼 짧고 묻는 말이 없으면 요약의 소제목이다(실물: 출판사 C 중단원 마무리 왼쪽 단)
            return null;
        }
        // 번호가 갑자기 크게 뛰면 본문 숫자일 수 있다
        if (lastNumber > 0 && number > lastNumber + 3) {
            return null;
        }
        return new Start(number, n.group(1), rest, false, null);
    }

    /** 구역 머리: 제목 줄(section_header)이거나, 연습·활동 말이 든 짧은 줄 */
    private boolean isHeader(Line line, String t, MathpixPage page, Map<String, Line> byId, int bodyFont, Kind current) {
        if (t.length() > 30 || NUMBER.matcher(t).matches() || LABELED.matcher(t).matches() || RANGE.matcher(t).matches()
                || ITEM.matcher(t).find() || LABEL_ONLY.matcher(t).matches()) {
            return false;
        }
        if (line.is("section_header")) {
            return true;
        }
        if (line.isContinuation()) {
            return false;
        }
        Kind k = rules.kind(t);
        return k != Kind.LESSON && t.length() <= 20;
    }

    /** 본문 문제 문단이 끝났는지: 새 문단이 하위 문항·보기·수식·그림이 아니면 끝 */
    private static boolean endsParagraph(Line line, String t, MathpixPage page, Map<String, Line> byId) {
        if (line.isContinuation() || line.is("math") || line.type().startsWith("diagram") || line.is("figure_label")
                || line.is("table")) {
            return false;
        }
        if (ITEM.matcher(t).find() || t.matches("^[①②③④⑤⑴⑵⑶⑷⑸].*")) {
            return false;
        }
        Line parent = line.parentId() == null ? null : byId.get(line.parentId());
        if (parent != null && Set.of("list_item", "multiple_choice_option", "multiple_choice_block").contains(parent.type())
                && ITEM.matcher(firstText(parent, page)).find()) {
            return false;
        }
        return true;
    }

    private static String firstText(Line container, MathpixPage page) {
        for (Line l : page.lines()) {
            if (container.id().equals(l.parentId()) && l.hasText()) {
                return l.text().strip();
            }
        }
        return container.text().strip();
    }

    private static void append(Draft d, String text, Line line, int page, boolean first) {
        String joiner;
        if (d.body.isEmpty()) {
            joiner = "";
        } else if (line.subtype().equals("continues_line_space")) {
            joiner = " ";
        } else if (line.subtype().equals("continues_line_no_space")) {
            joiner = "";
        } else {
            joiner = "\n";
        }
        d.body.append(joiner).append(text);
        d.pages.add(page);
        d.lines.add(line);
        d.linePage.put(line, page);
        d.minConfidence = Math.min(d.minConfidence, line.textConfidence());
    }

    private static Draft close(Draft open, List<Draft> done) {
        if (open != null) {
            flushFigures(open);
            open.pages.add(open.page);
            done.add(open);
        }
        return null;
    }

    private static void unitTitle(Draft open, List<Draft> done) {
        close(open, done);
    }

    /** 여백의 문제 표시. parts는 표시를 이루는 줄 id들 */
    record Anchor(int number, String label, Region region, List<String> parts, boolean[] used) {
    }

    /** "문제" + 같은 줄의 번호, 또는 "문제 03"/"열린 문제 05" 한 줄 */
    static List<Anchor> anchors(MathpixPage page) {
        List<Anchor> out = new ArrayList<>();
        List<Line> lines = page.lines();
        for (int k = 0; k < lines.size(); k++) {
            Line l = lines.get(k);
            Matcher m = ANCHOR.matcher(l.text().strip());
            if (!m.matches()) {
                continue;
            }
            if (m.group(1) != null) {
                out.add(new Anchor(Integer.parseInt(m.group(1)), m.group(1), l.region(), List.of(l.id()), new boolean[1]));
                continue;
            }
            // 번호가 다른 줄: 같은 줄 높이에서 오른쪽 가까이(또는 바로 다음 줄)
            for (int j = 0; j < lines.size(); j++) {
                Line n = lines.get(j);
                if (n != l && n.text().strip().matches("\\d{1,2}") && rowOverlap(l.region(), n.region())
                        && n.region().x() >= l.region().x() && n.region().x() - l.region().right() < 80) {
                    out.add(new Anchor(Integer.parseInt(n.text().strip()), n.text().strip(), l.region().union(n.region()),
                            List.of(l.id(), n.id()), new boolean[1]));
                    break;
                }
            }
        }
        return out;
    }

    /** 두 영역의 세로 가운데가 가까운가(같은 줄 높이) */
    static boolean rowOverlap(Region a, Region b) {
        double ca = a.y() + a.height() / 2.0;
        double cb = b.y() + b.height() / 2.0;
        return Math.abs(ca - cb) <= Math.max(a.height(), b.height()) * 0.8;
    }

    /** 첫 글자 줄이 번호인 제목 칸(실물: 출판사 A 문제 번호 칸) */
    private static boolean numberBox(Line container, MathpixPage page) {
        for (Line l : page.lines()) {
            if (container.id().equals(l.parentId()) && l.hasText()) {
                return NUMBER.matcher(l.text().strip()).matches();
            }
        }
        return false;
    }

    /** 쪽 위쪽 비율(구역 이름이 page_info로 오는 자리) */
    static final double TOP_ZONE = 0.12;

    private static boolean sameRow(Region a, Region b) {
        double ca = a.y() + a.height() / 2.0;
        double cb = b.y() + b.height() / 2.0;
        return Math.abs(ca - cb) <= Math.max(a.height(), b.height()) * 0.6;
    }

    private static boolean nextIsContinuation(MathpixPage page, int i) {
        for (int k = i + 1; k < page.lines().size(); k++) {
            Line n = page.lines().get(k);
            if (n.hasText()) {
                return n.isContinuation();
            }
        }
        return false;
    }

    private static void flushFigures(Draft d) {
        for (String m : d.pendingFigures) {
            d.body.append(d.body.isEmpty() ? "" : "\n").append("[그림:").append(m).append("]");
        }
        d.pendingFigures.clear();
    }

    static int bodyFont(MathpixPage page) {
        List<Integer> sizes = page.lines().stream().filter(l -> l.is("text") && l.fontSize() != null && l.hasText())
                .map(Line::fontSize).sorted().toList();
        return sizes.isEmpty() ? 0 : sizes.get(sizes.size() / 2);
    }

    private static double center(Region r, boolean x) {
        return x ? r.x() + r.width() / 2.0 : r.y() + r.height() / 2.0;
    }

    /**
     * (1)(2)… 줄이 보기인지 하위 문항인지. 같은 자리 글자 층의 첫 기호가 ①이면 보기, ⑴이면 하위 문항.
     * 글자 층에서 못 찾으면 문맥으로 추정한다(보기 칸으로 묶임 + 4개 이상이면 보기).
     */
    static Markers markers(Draft d, Map<Integer, PageText> texts, Map<Integer, MathpixPage> pages) {
        List<Line> items = d.lines.stream().filter(l -> ITEM.matcher(l.text().strip()).find()).toList();
        // 한 줄에 "(1) 구각형 (2) 이십각형"처럼 여럿이 있을 수 있다
        int count = (int) d.lines.stream().mapToLong(l -> ITEM_ANY.matcher(l.text()).results().count()).sum();
        if (count == 0) {
            return new Markers(MarkerKind.NONE, 0, false);
        }
        int circled = 0;
        int parenthesized = 0;
        for (Line l : d.lines) {
            if (!ITEM_ANY.matcher(l.text()).find()) {
                continue;
            }
            Integer page = d.linePage.get(l);
            PageText text = page == null ? null : texts.get(page);
            MathpixPage mp = page == null ? null : pages.get(page);
            if (text == null || mp == null || mp.width() == 0) {
                continue;
            }
            double s = text.width() / mp.width();
            Region r = l.region();
            for (TextLine tl : text.lines()) {
                if (overlaps(tl, r.x() * s, r.y() * s, r.width() * s, r.height() * s)) {
                    String tt = tl.text();
                    circled += tt.chars().filter(c -> c >= '①' && c <= '⑤').count();
                    parenthesized += tt.chars().filter(c -> c >= '⑴' && c <= '⑸').count();
                }
            }
        }
        if (circled > 0 && parenthesized == 0) {
            return new Markers(MarkerKind.CHOICES, count, false);
        }
        if (parenthesized > 0 && circled == 0) {
            return new Markers(MarkerKind.SUBQUESTIONS, count, false);
        }
        boolean question = d.body.toString().contains("것은?") || d.body.toString().strip().endsWith("?");
        return new Markers(count >= 4 && question ? MarkerKind.CHOICES : MarkerKind.SUBQUESTIONS, count, true);
    }

    static final Pattern ITEM_ANY = Pattern.compile("(?:^|\\s)\\(([1-9])\\)");

    private static boolean overlaps(TextLine t, double x, double y, double w, double h) {
        return t.x() < x + w && t.right() > x && t.y() < y + h && t.bottom() > y;
    }
}
