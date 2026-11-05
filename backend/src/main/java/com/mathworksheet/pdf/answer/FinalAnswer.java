package com.mathworksheet.pdf.answer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 정답 원문에서 최종 답만 규칙으로 뽑는다(설계서 5장 A-6, 14장 "규칙 먼저, 실패 시 AI 원문 인용").
 * 뽑은 답은 언제나 원문의 일부 글자 그대로다(새로 쓰지 않는다). 규칙으로 못 뽑으면 {@link Method#NONE}이고,
 * 2단계에서 AI가 원문 안에서 고르게 한다.
 */
public final class FinalAnswer {

    public enum Method {
        /** 답만 적혀 있음(빠른 정답, 본문 문제의 답) */
        SHORT,
        /** 하위 문항마다 계산 끝의 등식("(1) …, ∠x=50° (2) …") */
        SUB_EQUATION,
        /** "따라서 … 은/는 X 이다." */
        SENTENCE,
        /** 객관식 "따라서 … 것은 (4)이다." */
        CHOICE,
        /** 풀이 마지막 줄의 등식 */
        EQUATION,
        NONE
    }

    public record Result(String answer, Method method) {
    }

    /** 풀이 말(따라서, 이므로 …)이 없으면 이 길이까지는 답만 적힌 것으로 본다(하위 문항 답이 여러 줄일 수 있음) */
    static final int SHORT_MAX = 150;
    static final Pattern EXPLAINING = Pattern.compile("따라서|이므로|이때|라고\\s*하면|그러므로|즉,");
    /** 마지막 조사 뒤가 답: "따라서 구하는 정다각형은 정구각형이다." → 정구각형 */
    static final Pattern THEREFORE = Pattern.compile("따라서[^.]*(?:은|는|이|가)\\s+([^.]{1,40}?)\\s*(?:이다|입니다)\\s*\\)?\\s*\\.?\\s*$");
    /** "…그린다."처럼 문장으로 끝나면 답만 적힌 것이 아니다 */
    static final Pattern SENTENCE_END = Pattern.compile("다\\.?\\s*(\\[그림[^\\]]*\\])?\\s*$");
    static final Pattern CHOICE = Pattern.compile("따라서[^.]*?\\(([1-5])\\)\\s*이다");
    static final Pattern SUB = Pattern.compile("\\(([1-9])\\)");
    /** 등식의 왼쪽이 이만큼 짧으면 "x=50"처럼 통째로, 길면 오른쪽 값만 */
    static final int SHORT_LHS = 10;
    private static final String CIRCLED = "①②③④⑤";

    private FinalAnswer() {
    }

    public static Result extract(String text) {
        Result r = extractRaw(text);
        // 괄호·수식 구분자가 짝이 맞지 않는 조각은 답지에 실으면 안 된다(실물: "\()=18(\mathrm{~cm})\)")
        if (r.answer() != null && r.method() != Method.SHORT && !balanced(r.answer())) {
            return new Result(null, Method.NONE);
        }
        return r;
    }

    private static final Pattern SUB_NUMBER = Pattern.compile("[(（](\\d+)[)）]|([⑴-⒇])");

    /** 정답 속 서로 다른 하위 문항 번호 수("(1) 110° (2) 75°" → 2, "120°" → 0) */
    public static int subAnswers(String answer) {
        java.util.Set<String> numbers = new java.util.HashSet<>();
        Matcher m = SUB_NUMBER.matcher(answer);
        while (m.find()) {
            numbers.add(m.group(1) != null ? m.group(1) : String.valueOf(m.group(2).charAt(0) - '⑴' + 1));
        }
        return numbers.size();
    }

    /** \( \) 짝, 괄호 짝 */
    static boolean balanced(String s) {
        int math = 0;
        int paren = 0;
        int brace = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length() && (s.charAt(i + 1) == '(' || s.charAt(i + 1) == ')')) {
                math += s.charAt(i + 1) == '(' ? 1 : -1;
                i++;
                if (math < 0 || math > 1) {
                    return false;
                }
                continue;
            }
            if (c == '\\' && i + 1 < s.length()) {
                i++;
                continue;
            }
            paren += c == '(' ? 1 : c == ')' ? -1 : 0;
            brace += c == '{' ? 1 : c == '}' ? -1 : 0;
            if (paren < 0 || brace < 0) {
                return false;
            }
        }
        return math == 0 && paren == 0 && brace == 0;
    }

    /** 등식이 모두 "짧은 이름 = 값"이면 계산이 아니라 답 목록이다("\(\angle a=50^{\circ}, \angle b=80^{\circ}\)") */
    static boolean answerList(String part) {
        String body = part.replaceAll("\\\\[()\\[\\]]", "");
        for (String seg : body.split(",")) {
            int eq = seg.indexOf('=');
            if (eq < 0) {
                continue;
            }
            String lhs = seg.substring(0, eq).strip();
            if (seg.indexOf('=', eq + 1) >= 0 || lhs.length() > SHORT_LHS || lhs.matches(".*[+\\-×÷*/()].*")
                    || lhs.contains("\\times") || lhs.contains("\\frac")) {
                return false;
            }
        }
        return true;
    }

    private static Result extractRaw(String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            return new Result(null, Method.NONE);
        }
        boolean explaining = EXPLAINING.matcher(t).find();
        if (t.length() <= SHORT_MAX && !explaining && t.lines().count() <= 5 && !SENTENCE_END.matcher(t).find()) {
            if (t.chars().filter(ch -> ch == '=').count() <= subParts(t).size()) {
                // 등식이 하위 문항마다 하나 이하면 계산이 아니라 답이다("\(\angle x=50^{\circ}\)")
                return new Result(t, Method.SHORT);
            }
            // 하위 문항마다 계산이 적힌 짧은 풀이: 하위 문항마다 마지막 등식
            List<String> parts = subParts(t);
            List<String> answers = new ArrayList<>();
            for (String part : parts) {
                String body = part.replaceFirst("^\\(([1-9])\\)\\s*", "");
                String a = body.chars().filter(ch -> ch == '=').count() >= 2 && !answerList(body) ? lastEquation(body)
                        : body.strip();
                if (a == null || a.isEmpty()) {
                    answers.clear();
                    break;
                }
                answers.add(parts.size() > 1 ? part.substring(0, 3) + " " + a : a);
            }
            if (!answers.isEmpty()) {
                return new Result(String.join(" ", answers), Method.SUB_EQUATION);
            }
        }
        Matcher c = CHOICE.matcher(t);
        Integer last = null;
        while (c.find()) {
            last = Integer.parseInt(c.group(1));
        }
        if (last != null) {
            // Mathpix가 ④를 (4)로 바꾼다. 번호만 읽는다
            return new Result(String.valueOf(CIRCLED.charAt(last - 1)), Method.CHOICE);
        }
        String[] lines = t.split("\n");
        for (int k = lines.length - 1; k >= Math.max(0, lines.length - 3); k--) {
            Matcher s = THEREFORE.matcher(lines[k].strip());
            if (s.find()) {
                return new Result(s.group(1).strip(), Method.SENTENCE);
            }
        }
        String eq = lastEquation(lines[lines.length - 1]);
        if (eq != null && !eq.isBlank()) {
            return new Result(eq, Method.EQUATION);
        }
        return new Result(null, Method.NONE);
    }

    /** "(1) …(2) …"를 하위 문항별로 나눈다. 하위 문항이 없으면 통째로 */
    static List<String> subParts(String t) {
        List<String> parts = new ArrayList<>();
        Matcher m = SUB.matcher(t);
        List<Integer> starts = new ArrayList<>();
        int expected = 1;
        while (m.find()) {
            if (Integer.parseInt(m.group(1)) == expected) {
                starts.add(m.start());
                expected++;
            }
        }
        if (starts.size() < 2 || starts.getFirst() != 0) {
            parts.add(t);
            return parts;
        }
        for (int k = 0; k < starts.size(); k++) {
            parts.add(t.substring(starts.get(k), k + 1 < starts.size() ? starts.get(k + 1) : t.length()).strip());
        }
        return parts;
    }

    /**
     * 줄의 마지막 등식. "…, ∠x=50°" → "∠x=50°", "(넓이)=72-18π" → "72-18π". 수식 구분자·"이다"·마침표는 뺀다.
     * 돌려주는 글자는 원문의 연속된 일부다.
     */
    static String lastEquation(String line) {
        String s = line.strip().replaceAll("(\\\\\\)|\\\\\\]|이다|입니다|\\.|,)+\\s*$", "").strip();
        int eq = s.lastIndexOf('=');
        if (eq < 0) {
            return null;
        }
        String rhs = s.substring(eq + 1).strip();
        if (rhs.isEmpty() || rhs.length() > 40) {
            return null;
        }
        // 왼쪽: 바로 앞 쉼표·등호·여는 구분자까지
        int round = s.lastIndexOf("\\(", eq - 1);
        int square = s.lastIndexOf("\\[", eq - 1);
        int from = Math.max(Math.max(s.lastIndexOf(',', eq - 1), s.lastIndexOf('=', eq - 1)),
                Math.max(round < 0 ? -1 : round + 1, square < 0 ? -1 : square + 1));
        String lhs = from + 1 <= eq ? s.substring(from + 1, eq).strip() : "";
        // 왼쪽이 계산식뿐이면("1215-36=1179") 오른쪽 값만, 문자가 있으면("∠x=36°") 등식째
        String bare = lhs.replace("\\angle", "∠").replaceAll("\\\\[a-zA-Z]+", "");
        boolean arithmetic = !bare.matches(".*[A-Za-z가-힣∠△].*") && bare.matches(".*\\d.*");
        String out = !arithmetic && !lhs.isEmpty() && lhs.length() <= SHORT_LHS && !lhs.contains("(") ? s.substring(from + 1).strip() : rhs;
        // 수식 안에서 뽑았으면 수식으로 남긴다(구분자만 두르고 글자는 원문 그대로)
        boolean inMath = s.lastIndexOf("\\(", eq) > s.lastIndexOf("\\)", eq) || line.strip().endsWith("\\)") && line.contains("\\(");
        return inMath && !out.startsWith("\\(") ? "\\(" + out + "\\)" : out;
    }
}
