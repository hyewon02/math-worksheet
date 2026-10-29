package com.mathworksheet.worksheet.verify;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.difflib.DiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.mathworksheet.worksheet.pandoc.PandocRunner;
import com.mathworksheet.worksheet.verify.ProblemTextExtractor.Unit;
import com.mathworksheet.worksheet.verify.VerifyReport.Difference;
import com.mathworksheet.worksheet.verify.VerifyReport.UnitResult;

/**
 * 생성 후 검증(설계서 8장 "검증(역변환 비교)"). 만든 docx를 {@code docx+styles}로 다시 읽어 원고와 문제별로 비교한다.
 * <p>
 * LaTeX와 Word 수식(OMML)은 글자로 직접 비교할 수 없어서, Pandoc이 OMML을 다시 LaTeX로 바꾼 결과를 정규화해 비교한다.
 * 불일치가 있어도 내려받기를 막지 않고 문제 번호와 다른 부분을 보여준다(시험 직전 차단 방지, 설계서 13장).
 * <p>
 * 글자 비교 대상은 원본 문제의 본문·보기, 그리고 정답지에서는 정답이다. 해설·채점 기준·띠 그래프·난이도 표는
 * 글자를 비교하지 않고 "있어야 할 곳에 나왔는지"만 본다(설계서 8장). 학생용에 해설·채점 기준이 나오면 불일치다.
 */
public class RoundtripVerifier {

    static final String MANUSCRIPT_FORMAT = "markdown+tex_math_single_backslash";

    /** 차이 문구: 표 변환 필터를 거친 뒤에도 남은 LaTeX 덩어리. Pandoc은 이것을 경고 없이 버린다 */
    public static final String LEFTOVER_LATEX = "(Word에 나오지 않는 LaTeX)";
    /** 차이 문구: 있어야 할 해설·채점 기준·난이도 정리가 결과에 없음 */
    public static final String MISSING_SECTION = "(결과에 없음)";
    /** 차이 문구: 없어야 할 구역이 나옴(예: 학생용에 해설) */
    public static final String UNEXPECTED_SECTION = "(나오면 안 됨)";

    private final PandocRunner pandoc;
    private final Path tablesFilter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * @param tablesFilter 표 변환 필터(latex-tables.lua). 원고 쪽을 읽을 때 문제지 생성과 똑같이 적용해
     *                     LaTeX 표가 양쪽에서 함께 빠져도 "일치"로 보이는 사각지대를 없앤다
     */
    public RoundtripVerifier(PandocRunner pandoc, Path tablesFilter) {
        this.pandoc = pandoc;
        this.tablesFilter = tablesFilter;
    }

    /** 정답지인지는 결과 docx에 정답 줄(Answer 스타일)이 있는지로 정한다(CLI·예전 호출용) */
    public VerifyReport verify(Path manuscript, Path docx, Path workDir) {
        return verify(manuscript, docx, workDir, null);
    }

    /** @param answers 정답지면 true(정답까지 비교, 해설·채점 기준이 있어야 함), 학생용이면 false */
    public VerifyReport verify(Path manuscript, Path docx, Path workDir, boolean answers) {
        return verify(manuscript, docx, workDir, Boolean.valueOf(answers));
    }

    private VerifyReport verify(Path manuscript, Path docx, Path workDir, Boolean answers) {
        JsonNode expectedAst = toAst(manuscript, List.of("-f", MANUSCRIPT_FORMAT,
                "--lua-filter=" + tablesFilter.toAbsolutePath()), workDir);
        JsonNode actualAst = toAst(docx, List.of("-f", "docx+styles"), workDir);
        boolean answerSheet = answers != null ? answers : hasStyle(actualAst, "Answer");
        return compare(manuscript.toString(), docx.toString(),
                ProblemTextExtractor.fromManuscript(expectedAst, answerSheet), ProblemTextExtractor.fromRoundtrip(actualAst));
    }

    /** AST 어딘가에 이 custom-style이 붙은 블록이 있는지 */
    static boolean hasStyle(JsonNode node, String style) {
        if (node.isObject() && "Div".equals(node.path("t").asText())) {
            for (JsonNode kv : node.path("c").get(0).get(2)) {
                if ("custom-style".equals(kv.get(0).asText()) && style.equals(kv.get(1).asText())) {
                    return true;
                }
            }
        }
        if (node.isContainerNode()) {
            for (JsonNode child : node) {
                if (hasStyle(child, style)) {
                    return true;
                }
            }
        }
        return false;
    }

    static VerifyReport compare(String manuscript, String docx, Map<String, Unit> expected, Map<String, Unit> actual) {
        Set<String> keys = new LinkedHashSet<>(expected.keySet());
        keys.addAll(actual.keySet());
        List<UnitResult> results = new ArrayList<>();
        for (String key : keys) {
            Unit e = expected.get(key);
            Unit a = actual.get(key);
            if (e == null || a == null) {
                results.add(new UnitResult(key, false, e == null ? 0 : e.mathCount(), a == null ? 0 : a.mathCount(),
                        e == null ? null : e.text(), a == null ? null : a.text(),
                        List.of(new Difference("", e == null ? "(원고에 없음)" : "(문제 전체)", a == null ? "(결과에 없음)" : "(문제 전체)"))));
                continue;
            }
            String ne = normalize(e.text());
            String na = normalize(a.text());
            List<Difference> differences = new ArrayList<>();
            for (String latex : e.leftoverLatex()) {
                differences.add(new Difference("", latex, LEFTOVER_LATEX));
            }
            differences.addAll(differences(ne, na));
            // 형식만 검사하는 구역(해설·채점 기준·띠 그래프·난이도 표): 있어야 할 곳에 나왔는지만 본다
            for (String section : e.sections()) {
                if (!a.sections().contains(section)) {
                    differences.add(new Difference("", "(" + section + ")", MISSING_SECTION));
                }
            }
            for (String section : a.sections()) {
                if (!e.sections().contains(section)) {
                    differences.add(new Difference("", UNEXPECTED_SECTION, "(" + section + ")"));
                }
            }
            boolean matched = differences.isEmpty() && e.mathCount() == a.mathCount();
            results.add(new UnitResult(key, matched, e.mathCount(), a.mathCount(), e.text(), a.text(), differences));
        }
        return new VerifyReport(manuscript, docx, results);
    }

    /** ⟦…⟧ 안은 수식 규칙, 밖은 글자 규칙으로 정규화 */
    static String normalize(String text) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int open = text.indexOf('⟦', i);
            if (open < 0) {
                out.append(ComparisonNormalizer.text(text.substring(i)));
                break;
            }
            int close = text.indexOf('⟧', open);
            out.append(ComparisonNormalizer.text(text.substring(i, open)));
            out.append('⟦').append(ComparisonNormalizer.math(text.substring(open + 1, close))).append('⟧');
            i = close + 1;
        }
        return out.toString();
    }

    private static List<Difference> differences(String expected, String actual) {
        List<String> e = expected.codePoints().mapToObj(Character::toString).toList();
        List<String> a = actual.codePoints().mapToObj(Character::toString).toList();
        List<Difference> result = new ArrayList<>();
        for (AbstractDelta<String> delta : DiffUtils.diff(e, a).getDeltas()) {
            int at = delta.getSource().getPosition();
            String before = String.join("", e.subList(Math.max(0, at - 12), at));
            result.add(new Difference(before, String.join("", delta.getSource().getLines()),
                    String.join("", delta.getTarget().getLines())));
        }
        return result;
    }

    private JsonNode toAst(Path input, List<String> reading, Path workDir) {
        List<String> args = new ArrayList<>(reading);
        args.addAll(List.of("-t", "json", input.toAbsolutePath().toString()));
        String json = pandoc.run(args, workDir);
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("pandoc JSON을 읽을 수 없습니다: " + input, e);
        }
    }
}
