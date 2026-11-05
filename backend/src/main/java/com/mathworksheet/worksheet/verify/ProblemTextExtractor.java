package com.mathworksheet.worksheet.verify;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Pandoc JSON AST에서 문제별 "비교할 글자"를 뽑는다.
 * <ul>
 *   <li>원고: {@code ::: {.problem num=…}} 구역 단위. 정답지와 비교할 때만 {@code answer} 구역 글자를 문제 끝에 붙인다.
 *       {@code explanation}·{@code rubric}·{@code difficulty} 구역은 글자 비교에서 빼고 "있어야 할 구역"으로만 센다.</li>
 *   <li>역변환 결과({@code docx+styles}): 스타일 이름이 {@code custom-style}로 남는다. ProblemNumber 글자가 나오면
 *       새 문제가 시작된다. 프로그램이 붙인 번호·{@code <보 기>} 제목·정답표는 뺀다. 정답 줄(Answer)은 앞의 "정답"을 떼고
 *       문제 끝에 붙인다("정답 미입력" 줄은 뺀다). 해설(Explanation)·채점 기준 표(Rubric)·난이도 표(DifficultyTable)·
 *       띠 그래프는 글자 비교에서 빼고 "나온 구역"으로만 센다(설계서 8장: 형식만 검사).</li>
 * </ul>
 * 묶음 문제의 공통 지문은 "묶음@첫 하위 문제 번호"를 키로 따로 비교한다.
 * <p>
 * 유형 연습지(v2 5단계): 회차 제목({@code ::: section} ↔ SectionTitle 단락)이 나오면 번호가 1부터 다시 시작하므로 그 뒤 문제의
 * 키는 "회차2/3"(둘째 회차의 3번)이 된다. 회차 제목은 "회차2 제목" 단위로, 유형 이름({@code ::: typelabel} ↔ 번호 줄 위
 * TypeLabel 단락)은 그 문제의 구역으로 "있는지·어디 있는지"만 본다(글자 비교 안 함). 회차 제목이 없으면 키는 예전과 같다.
 * 수식은 {@code ⟦…⟧}로 감싸 차이를 보여줄 때 수식 구간을 알아볼 수 있게 한다.
 */
public final class ProblemTextExtractor {

    public static final String GROUP_PREFIX = "묶음@";
    /** 첫 쪽 난이도 정리(띠 그래프 + 난이도 표)의 비교 단위 이름 */
    public static final String DIFFICULTY_KEY = "난이도 정리";

    /** 형식만 검사하는 구역 이름(비교 결과 문구로도 쓴다) */
    public static final String EXPLANATION = "해설";
    public static final String RUBRIC = "채점 기준";
    public static final String DIFFICULTY_TABLE = "난이도 표";
    public static final String DIFFICULTY_BAND = "띠 그래프";
    public static final String SECTION_TITLE = "회차 제목";
    public static final String TYPE_LABEL = "유형 이름";
    static final String SECTION_PREFIX = "회차";

    /** 회차 안 문제의 비교 키. 회차 제목이 없으면(0) 번호 그대로 */
    static String problemKey(int section, String number) {
        return section == 0 ? number : SECTION_PREFIX + section + "/" + number;
    }

    /** 회차 제목 단위의 키 */
    static String sectionKey(int section) {
        return SECTION_PREFIX + section + " 제목";
    }

    /** 프로그램이 붙이는 단락 스타일. 비교에서 뺀다(Answer는 따로 정답으로 모은다) */
    static final Set<String> GENERATED_PARAGRAPH_STYLES = Set.of("BogiTitle", "AnswerTable");

    private static final Set<String> BLOCK_TYPES = Set.of("Plain", "Para", "LineBlock", "CodeBlock", "RawBlock",
            "BlockQuote", "OrderedList", "BulletList", "DefinitionList", "Header", "HorizontalRule", "Table",
            "Figure", "Div");

    /**
     * @param leftoverLatex 원고 쪽에 남은 LaTeX 덩어리(RawBlock/RawInline, 형식 tex·latex). Pandoc docx 출력은 이것을
     *                      경고 없이 버리므로, 하나라도 있으면 그 문제는 불일치다(표 변환 필터를 거친 뒤 기준)
     */
    /**
     * @param sections 형식만 검사하는 구역(해설, 채점 기준, 난이도 표, 띠 그래프). 원고 쪽은 "있어야 할 것", 결과 쪽은 "나온 것"
     */
    public record Unit(String text, int mathCount, List<String> leftoverLatex, Set<String> sections) {

        public Unit {
            leftoverLatex = List.copyOf(leftoverLatex);
            sections = Set.copyOf(sections);
        }

        public Unit(String text, int mathCount, List<String> leftoverLatex) {
            this(text, mathCount, leftoverLatex, Set.of());
        }

        public Unit(String text, int mathCount) {
            this(text, mathCount, List.of());
        }
    }

    private ProblemTextExtractor() {
    }

    // ---------- 원고 ----------

    /** 학생용과 비교할 원고 단위(정답·해설·채점 기준 없음) */
    public static Map<String, Unit> fromManuscript(JsonNode ast) {
        return fromManuscript(ast, false);
    }

    /** @param answers 정답지와 비교하면 true: 정답 글자를 문제 끝에 붙이고 해설·채점 기준 구역이 있어야 한다 */
    public static Map<String, Unit> fromManuscript(JsonNode ast, boolean answers) {
        Map<String, Unit> units = new LinkedHashMap<>();
        for (JsonNode block : ast.path("blocks")) {
            if ("Div".equals(type(block)) && hasClass(block.path("c").get(0), "difficulty")) {
                units.put(DIFFICULTY_KEY, new Unit("", 0, List.of(), Set.of(DIFFICULTY_BAND, DIFFICULTY_TABLE)));
            }
        }
        int[] section = {0};
        for (JsonNode block : ast.path("blocks")) {
            if ("Div".equals(type(block)) && hasClass(block.path("c").get(0), "section")) {
                section[0]++;
                units.put(sectionKey(section[0]), new Unit("", 0, List.of(), Set.of(SECTION_TITLE)));
                continue;
            }
            manuscriptBlock(block, units, answers, section[0]);
        }
        return units;
    }

    private static void manuscriptBlock(JsonNode block, Map<String, Unit> units, boolean answers, int section) {
        if (!"Div".equals(type(block))) {
            return;
        }
        JsonNode attr = block.path("c").get(0);
        JsonNode children = block.path("c").get(1);
        if (hasClass(attr, "problem")) {
            Collector c = new Collector();
            for (JsonNode child : children) {
                JsonNode childAttr = "Div".equals(type(child)) ? child.path("c").get(0) : null;
                if (childAttr != null && hasClass(childAttr, "answer")) {
                    if (answers) {
                        c.answer().block(child);
                    }
                } else if (childAttr != null && hasClass(childAttr, "explanation")) {
                    if (answers) {
                        c.sections.add(EXPLANATION);
                    }
                } else if (childAttr != null && hasClass(childAttr, "rubric")) {
                    if (answers) {
                        c.sections.add(RUBRIC);
                    }
                } else if (childAttr != null && hasClass(childAttr, "typelabel")) {
                    c.sections.add(TYPE_LABEL);
                } else {
                    c.block(child);
                }
            }
            units.put(problemKey(section, attribute(attr, "num")), c.unit());
        } else if (hasClass(attr, "group")) {
            Collector stem = new Collector();
            String firstNum = null;
            Map<String, Unit> problems = new LinkedHashMap<>();
            for (JsonNode child : children) {
                if ("Div".equals(type(child)) && hasClass(child.path("c").get(0), "problem")) {
                    if (firstNum == null) {
                        firstNum = attribute(child.path("c").get(0), "num");
                    }
                    manuscriptBlock(child, problems, answers, section);
                } else {
                    stem.block(child);
                }
            }
            units.put(GROUP_PREFIX + problemKey(section, firstNum), stem.unit());
            units.putAll(problems);
        }
    }

    // ---------- 역변환 결과 ----------

    public static Map<String, Unit> fromRoundtrip(JsonNode ast) {
        RoundtripWalker walker = new RoundtripWalker();
        for (JsonNode block : ast.path("blocks")) {
            walker.block(block, null);
        }
        walker.finish();
        return walker.result();
    }

    private static final class RoundtripWalker {
        final Map<String, Unit> units = new LinkedHashMap<>();
        String currentKey;
        Collector current;
        Collector pendingGroup;
        /** "정답" 줄이 나온 문제. 그 뒤 Answer 단락은 같은 정답의 이어지는 줄이다 */
        Collector answerOwner;
        /** 첫 문제 앞의 난이도 정리에서 나온 구역 */
        final Set<String> difficulty = new LinkedHashSet<>();
        /** 지금까지 나온 회차 제목 수(유형 연습지). 0이면 키가 번호 그대로다 */
        int section;
        /** 번호 줄 위에 유형 이름이 나왔다: 다음에 시작하는 문제의 구역이다 */
        boolean pendingTypeLabel;

        void block(JsonNode block, String style) {
            String t = type(block);
            if ("Div".equals(t)) {
                JsonNode attr = block.path("c").get(0);
                String divStyle = attribute(attr, "custom-style");
                for (JsonNode child : block.path("c").get(1)) {
                    block(child, divStyle != null ? divStyle : style);
                }
                return;
            }
            if ("Table".equals(t)) {
                String tableStyle = attribute(block.path("c").get(0), "custom-style");
                if ("DifficultyTable".equals(tableStyle)) {
                    difficulty.add(DIFFICULTY_TABLE);
                    return;
                }
                if ("Rubric".equals(tableStyle)) {
                    if (current != null) {
                        current.sections.add(RUBRIC);
                    }
                    return;
                }
                if ("AnswerTable".equals(tableStyle)) {
                    return;
                }
                if ("SideFigure".equals(tableStyle)) {
                    // 오른쪽 그림 배치용 표: 칸 안이 문제 본문이다. 번호도 칸 안에 있으므로 본문처럼 차례로 읽는다
                    sideCells(block.path("c"));
                    return;
                }
            }
            if (style != null && GENERATED_PARAGRAPH_STYLES.contains(style)) {
                return;
            }
            if ("SectionTitle".equals(style)) {
                // 회차 제목: 앞 문제를 닫고 번호를 새로 센다. 제목 글자는 비교하지 않는다(위치만)
                finish();
                section++;
                units.put(sectionKey(section), new Unit("", 0, List.of(), Set.of(SECTION_TITLE)));
                return;
            }
            if ("TypeLabel".equals(style)) {
                pendingTypeLabel = true;
                return;
            }
            if ("Explanation".equals(style)) {
                if (current != null) {
                    current.sections.add(EXPLANATION);
                }
                return;
            }
            if ("Answer".equals(style)) {
                // 첫 문제 앞(빠른 정답표 제목)은 비교 대상이 아니다. 정답 줄은 "정답" 뒤 글자만 정답으로 모은다
                if (current != null && ("Para".equals(t) || "Plain".equals(t))) {
                    Collector line = new Collector();
                    line.block(block);
                    String text = line.text.toString().strip();
                    if (text.startsWith("정답") && !text.startsWith("정답 미입력")) {
                        Collector answer = current.answer();
                        answer.text.append(text.substring("정답".length()).strip()).append('\n');
                        answer.mathCount += line.mathCount;
                        answerOwner = current;
                    } else if (answerOwner == current && !text.isEmpty()) {
                        // 정답 안의 줄 수식(\[ \])은 Word에서 다음 Answer 단락이 된다: 같은 정답의 이어지는 줄
                        Collector answer = current.answer();
                        answer.text.append(text).append('\n');
                        answer.mathCount += line.mathCount;
                    }
                }
                return;
            }
            // 첫 문제 앞의 그림은 난이도 띠 그래프다
            if (current == null && pendingGroup == null && "Figure".equals(style) && containsImage(block)) {
                difficulty.add(DIFFICULTY_BAND);
                return;
            }
            // 묶음 공통 지문 앞의 "[9~10]"도 ProblemNumber 글자라서, 문제 시작으로 보기 전에 묶음부터 가려낸다
            if (!"GroupStem".equals(style) && ("Para".equals(t) || "Plain".equals(t))) {
                String number = problemNumber(block.path("c"));
                if (number != null) {
                    startProblem(number);
                }
            }
            if ("GroupStem".equals(style)) {
                if (pendingGroup == null) {
                    pendingGroup = new Collector();
                }
                pendingGroup.block(block);
                return;
            }
            // 공통 지문이 시작된 뒤 첫 하위 문제 번호 전까지는 모두 공통 지문이다(지문 속 표·그림은 GroupStem 스타일이 아니다)
            if (pendingGroup != null) {
                pendingGroup.block(block);
                return;
            }
            if (current != null) {
                current.block(block);
            }
            // 첫 문제 앞(정답지의 빠른 정답표 등)은 비교 대상이 아니다
        }

        private void sideCells(JsonNode node) {
            if (node.isObject() && BLOCK_TYPES.contains(type(node))) {
                block(node, null);
            } else if (node.isContainerNode()) {
                for (Iterator<JsonNode> it = node.elements(); it.hasNext(); ) {
                    sideCells(it.next());
                }
            }
        }

        void startProblem(String number) {
            finish();
            if (pendingGroup != null) {
                units.put(GROUP_PREFIX + problemKey(section, number), pendingGroup.unit());
                pendingGroup = null;
            }
            currentKey = problemKey(section, number);
            current = new Collector();
            if (pendingTypeLabel) {
                current.sections.add(TYPE_LABEL);
                pendingTypeLabel = false;
            }
        }

        void finish() {
            if (current != null) {
                units.put(currentKey, current.unit());
                current = null;
            }
        }

        Map<String, Unit> result() {
            if (difficulty.isEmpty()) {
                return units;
            }
            Map<String, Unit> out = new LinkedHashMap<>();
            out.put(DIFFICULTY_KEY, new Unit("", 0, List.of(), difficulty));
            out.putAll(units);
            return out;
        }
    }

    private static boolean containsImage(JsonNode node) {
        if (node.isObject() && "Image".equals(type(node))) {
            return true;
        }
        if (node.isContainerNode()) {
            for (Iterator<JsonNode> it = node.elements(); it.hasNext(); ) {
                if (containsImage(it.next())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 단락 안 ProblemNumber 글자에서 숫자만 꺼낸다("12." → "12") */
    private static String problemNumber(JsonNode inlines) {
        for (JsonNode inline : inlines) {
            if ("Span".equals(type(inline)) && "ProblemNumber".equals(attribute(inline.path("c").get(0), "custom-style"))) {
                Collector c = new Collector();
                c.inlines(inline.path("c").get(1));
                String digits = c.text.toString().replaceAll("[^0-9]", "");
                return digits.isEmpty() ? null : digits;
            }
        }
        return null;
    }

    // ---------- 글자 모으기 ----------

    private static final class Collector {
        final StringBuilder text = new StringBuilder();
        final List<String> leftoverLatex = new ArrayList<>();
        final Set<String> sections = new LinkedHashSet<>();
        int mathCount;
        /** 정답 글자(정답지 비교에서만). 문제 글자 끝에 붙인다 */
        Collector answer;

        Collector answer() {
            if (answer == null) {
                answer = new Collector();
            }
            return answer;
        }

        Unit unit() {
            if (answer == null) {
                return new Unit(text.toString().strip(), mathCount, leftoverLatex, sections);
            }
            List<String> latex = new ArrayList<>(leftoverLatex);
            latex.addAll(answer.leftoverLatex);
            return new Unit(text.toString().strip() + "\n" + answer.text.toString().strip(),
                    mathCount + answer.mathCount, latex, sections);
        }

        /** RawBlock/RawInline의 c = [형식, 내용] */
        void raw(JsonNode c) {
            String format = c.get(0).asText();
            if ("tex".equals(format) || "latex".equals(format)) {
                leftoverLatex.add(c.get(1).asText());
            }
        }

        void block(JsonNode block) {
            JsonNode c = block.path("c");
            switch (type(block)) {
                case "Para", "Plain" -> {
                    inlines(c);
                    text.append('\n');
                }
                case "Header" -> {
                    inlines(c.get(2));
                    text.append('\n');
                }
                case "LineBlock" -> {
                    for (JsonNode line : c) {
                        inlines(line);
                        text.append('\n');
                    }
                }
                case "CodeBlock" -> text.append(c.get(1).asText()).append('\n');
                case "Div" -> {
                    for (JsonNode child : c.get(1)) {
                        block(child);
                    }
                }
                case "RawBlock" -> raw(c);
                case "HorizontalRule" -> {
                }
                // 표, 목록, 인용, 그림 캡션: 안에 든 블록을 문서 순서대로 찾아 모은다
                default -> scanBlocks(c);
            }
        }

        void scanBlocks(JsonNode node) {
            if (node.isObject() && BLOCK_TYPES.contains(type(node))) {
                block(node);
            } else if (node.isContainerNode()) {
                for (Iterator<JsonNode> it = node.elements(); it.hasNext(); ) {
                    scanBlocks(it.next());
                }
            }
        }

        void inlines(JsonNode inlines) {
            for (JsonNode inline : inlines) {
                inline(inline);
            }
        }

        void inline(JsonNode inline) {
            JsonNode c = inline.path("c");
            switch (type(inline)) {
                case "Str" -> text.append(c.asText());
                case "Space", "SoftBreak", "LineBreak" -> text.append(' ');
                case "Math" -> {
                    mathCount++;
                    text.append('⟦').append(c.get(1).asText()).append('⟧');
                }
                case "Code" -> text.append(c.get(1).asText());
                case "Span" -> {
                    if (!"ProblemNumber".equals(attribute(c.get(0), "custom-style"))) {
                        inlines(c.get(1));
                    }
                }
                case "Quoted" -> {
                    String q = "SingleQuote".equals(type(c.get(0))) ? "'" : "\"";
                    text.append(q);
                    inlines(c.get(1));
                    text.append(q);
                }
                case "Emph", "Strong", "Underline", "Strikeout", "Superscript", "Subscript", "SmallCaps" -> inlines(c);
                case "Link", "Cite" -> inlines(c.get(1));
                // 결과 쪽 RawInline은 필터가 넣은 탭(openxml) 등이라 글자가 아니다. 원고 쪽 tex는 남은 LaTeX로 따로 센다.
                case "RawInline" -> raw(c);
                // 그림은 글자 비교 대상이 아니다.
                default -> {
                }
            }
        }
    }

    // ---------- AST 도우미 ----------

    private static String type(JsonNode node) {
        return node.path("t").asText();
    }

    private static boolean hasClass(JsonNode attr, String cls) {
        for (JsonNode c : attr.get(1)) {
            if (cls.equals(c.asText())) {
                return true;
            }
        }
        return false;
    }

    private static String attribute(JsonNode attr, String key) {
        for (JsonNode kv : attr.get(2)) {
            if (key.equals(kv.get(0).asText())) {
                return kv.get(1).asText();
            }
        }
        return null;
    }
}
