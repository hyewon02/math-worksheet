package com.mathworksheet.ai.check;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 두 답이 같은지 본다(설계서 5장 변형 검산 4). 비교용 변환만 하고 저장하는 답은 바꾸지 않는다.
 * <ul>
 *   <li>하위 문항 "(1) … (2) …"은 각각 비교한다.</li>
 *   <li>값이 수식이면 계산해서 비교한다(분수·소수·π·√·거듭제곱). 단위(cm², °, 개 …)와 "x=", "∠x=" 같은 왼쪽은 뗀다.</li>
 *   <li>값이 여럿("ㄱ, ㄷ", "2, 6")이면 순서와 상관없이 짝을 맞춘다.</li>
 *   <li>계산이 안 되는 답(정팔각형, 모서리 DF)은 공백·전각을 무시한 글자 비교.</li>
 * </ul>
 */
public final class AnswerCompare {

    public record Verdict(boolean same, String reason) {
    }

    private static final Pattern SUB = Pattern.compile("[(（]\\s*([1-9])\\s*[)）]|([⑴-⑼])");
    private static final double EPS = 1e-9;

    private AnswerCompare() {
    }

    public static Verdict compare(String expected, String actual) {
        if (expected == null || actual == null || expected.isBlank() || actual.isBlank()) {
            return new Verdict(false, "답이 비어 있음");
        }
        List<String> a = parts(expected);
        List<String> b = parts(actual);
        if (a.size() != b.size()) {
            return new Verdict(false, "하위 문항 수가 다름(" + a.size() + " / " + b.size() + ")");
        }
        for (int i = 0; i < a.size(); i++) {
            if (!sameItems(a.get(i), b.get(i))) {
                return new Verdict(false, (a.size() > 1 ? "(" + (i + 1) + ") " : "") + "값이 다름: " + a.get(i) + " / " + b.get(i));
            }
        }
        return new Verdict(true, "같음");
    }

    /** 하위 문항 표시로 나눈다. 1부터 차례로 나올 때만 하위 문항으로 본다 */
    public static List<String> parts(String s) {
        String t = Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("\\\\[()\\[\\]]", " ");
        Matcher m = SUB.matcher(t);
        List<Integer> starts = new ArrayList<>();
        List<Integer> ends = new ArrayList<>();
        int expected = 1;
        while (m.find()) {
            int n = m.group(1) != null ? Integer.parseInt(m.group(1)) : m.group(2).charAt(0) - '⑴' + 1;
            if (n == expected) {
                starts.add(m.start());
                ends.add(m.end());
                expected++;
            }
        }
        List<String> out = new ArrayList<>();
        if (starts.size() < 2) {
            out.add(t.strip());
            return out;
        }
        for (int k = 0; k < starts.size(); k++) {
            out.add(t.substring(ends.get(k), k + 1 < starts.size() ? starts.get(k + 1) : t.length()).strip());
        }
        return out;
    }

    static boolean sameItems(String a, String b) {
        List<String> x = items(a);
        List<String> y = items(b);
        if (x.size() != y.size()) {
            // "∠x=50°"와 "50°"처럼 쉼표가 없는 하나짜리는 그대로 비교
            return x.size() == 1 && y.size() == 1 && sameOne(a, b);
        }
        List<String> rest = new ArrayList<>(y);
        for (String i : x) {
            String hit = rest.stream().filter(j -> sameOne(i, j)).findFirst().orElse(null);
            if (hit == null) {
                return false;
            }
            rest.remove(hit);
        }
        return true;
    }

    /** 쉼표로 나눈 값들. 수식 안의 쉼표(좌표 등)는 나누지 않는다 */
    static List<String> items(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '(' || c == '{' || c == '[') {
                depth++;
            } else if (c == ')' || c == '}' || c == ']') {
                depth--;
            }
            if ((c == ',' || c == '，' || c == '、') && depth <= 0) {
                out.add(cur.toString().strip());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().strip());
        out.removeIf(String::isEmpty);
        return out;
    }

    /** "∠BOC (또는 ∠COB)"처럼 정답지가 다른 표기를 함께 적었으면 어느 쪽과 같아도 된다 */
    private static final Pattern ALSO = Pattern.compile("^(.*?)\\s*[(（]\\s*또는\\s*(.+?)\\s*[)）]\\s*$");

    static boolean sameOne(String a, String b) {
        for (String side : new String[] {a, b}) {
            Matcher m = ALSO.matcher(side.replaceAll("\\\\[()\\[\\]]", "").strip());
            if (m.matches()) {
                String other = side == a ? b : a;
                return sameOne(m.group(1), other) || sameOne(m.group(2), other);
            }
        }
        String x = clean(a);
        String y = clean(b);
        Double vx = value(x);
        Double vy = value(y);
        if (vx != null && vy != null) {
            return close(vx, vy);
        }
        return squash(x).equals(squash(y)) || sameWithLetters(x, y);
    }

    private static boolean close(double a, double b) {
        return Math.abs(a - b) <= EPS * Math.max(1, Math.abs(a));
    }

    /** 문자를 넣어 볼 값 두 벌(우연히 같아지지 않게 서로 무관한 수) */
    private static final double[][] TRIAL = {{1.7182, 2.3026, 3.1416, 0.5772, 1.4142, 2.6458},
            {2.9957, 0.6931, 1.6487, 3.8712, 0.3679, 1.2599}};

    /**
     * 문자식(예: a/3와 1/3 a, 2πr와 2rπ): 두 쪽에 쓰인 한 글자 문자가 같고, 문자에 값 두 벌을 넣어 계산한 값이 모두 같으면 같은 답(11-07 사용자 승인).
     * 비교에만 쓰고 저장하는 답은 바꾸지 않는다
     */
    static boolean sameWithLetters(String a, String b) {
        String x = prep(a);
        String y = prep(b);
        java.util.SortedSet<Character> lx = letters(x);
        if (lx.isEmpty() || !lx.equals(letters(y))) {
            return false;
        }
        for (double[] trial : TRIAL) {
            java.util.Map<Character, Double> vars = new java.util.HashMap<>();
            int i = 0;
            for (char c : lx) {
                vars.put(c, trial[i++ % trial.length] + i / 7.0);
            }
            Double vx = eval(x, vars);
            Double vy = eval(y, vars);
            if (vx == null || vy == null || !close(vx, vy)) {
                return false;
            }
        }
        return true;
    }

    /** 수식 명령(\frac 등)을 뺀 뒤 남은 한 글자 문자 */
    private static java.util.SortedSet<Character> letters(String t) {
        java.util.SortedSet<Character> out = new java.util.TreeSet<>();
        for (char c : t.replaceAll("\\\\[a-zA-Z]+", "").toCharArray()) {
            if (c >= 'a' && c <= 'z') {
                out.add(c);
            }
        }
        return out;
    }

    /** 표기 정리(비교용): 수식 명령·단위·왼쪽 이름 떼기 */
    static String clean(String s) {
        String t = Normalizer.normalize(s, Normalizer.Form.NFKC)
                .replaceAll("\\\\[()\\[\\]]", "")
                .replace("\\left", "").replace("\\right", "")
                .replaceAll("\\\\(mathrm|text|textrm|operatorname)\\s*\\{([^{}]*)}", "$2")
                .replace("~", " ").replace("\\,", " ").replace("\\;", " ").replace("\\!", "")
                .replace("^{\\circ}", "°").replace("^\\circ", "°").replace("\\circ", "°").replace("\\degree", "°")
                .replace("\\angle", "∠").replace("\\triangle", "△")
                .replaceAll("(이다|입니다|이므로)\\.?$", "").replaceAll("[.。]$", "")
                .strip();
        // 마지막 등호의 왼쪽이 이름(x, ∠x, AB, (넓이))이면 뗀다
        int eq = t.lastIndexOf('=');
        if (eq > 0) {
            String lhs = t.substring(0, eq).strip();
            // 왼쪽이 계산식이어도("12×9/2=54") 오른쪽 값으로 비교한다
            if (lhs.matches("[∠△]?\\s*[A-Za-z가-힣()\\s]{1,12}") || value(lhs.replace("°", "")) != null) {
                t = t.substring(eq + 1).strip();
            }
        }
        // "원주: 8π cm"처럼 앞에 붙은 이름은 뗀다
        t = t.replaceFirst("^[가-힣][가-힣\\s]{0,10}:\\s*", "");
        // 끝의 단위(여러 번)
        String prev;
        do {
            prev = t;
            t = t.replaceAll("\\(\\s*(?:mm|cm|km|m|kg|g|mL|L)\\s*(?:\\^\\s*\\{?[23]\\}?|[²³23])?\\s*\\)$", "")
                    .replaceAll("(?<=[0-9)}π\\s])(?:mm|cm|km|m|kg|g|mL|L)\\s*(?:\\^\\s*\\{?[23]\\}?|[²³23])?$", "")
                    .replaceAll("\\(\\s*(?:개|번|명|쌍|가지|배|초|분|시간|원|살|장|권)\\s*\\)$", "")
                    .replaceAll("(?:°|개|번|명|쌍|가지|배|초|분|시간|원|살|장|권|cm²|cm³|m²|m³)\\s*$", "")
                    .replaceAll("\\(\\s*\\)$", "")
                    .strip();
        } while (!t.equals(prev));
        return t;
    }

    static String squash(String s) {
        return s.replaceAll("[\\s{}]", "").replace("\\overline", "").replace("\\overparen", "").replace("\\widehat", "")
                .replace("◯", "○").toLowerCase();
    }

    /** 계산되면 값, 아니면 null */
    static Double value(String s) {
        return eval(prep(s), null);
    }

    private static String prep(String s) {
        return s.replaceAll("\\\\[dt]frac", "\\\\frac").replace("\\times", "*").replace("×", "*").replace("\\cdot", "*")
                .replace("·", "*").replace("\\div", "/").replace("÷", "/").replace("\\pi", "π").replace("−", "-")
                .replaceAll("\\s+", "");
    }

    /** @param vars 문자 값(null이면 문자가 있으면 계산하지 않음) */
    private static Double eval(String t, java.util.Map<Character, Double> vars) {
        if (t.isEmpty() || !t.matches("[0-9.+\\-*/^()π{}\\\\a-z\\[\\]]+") || !t.matches(".*[0-9π].*") && vars == null) {
            return null;
        }
        try {
            Parser p = new Parser(t, vars);
            double v = p.expr();
            return p.pos == t.length() && Double.isFinite(v) ? v : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 작은 수식 계산기: + - * / ^, 괄호·중괄호, \frac{}{}, \sqrt{}, π, 곱셈 기호 생략(2π, 3\sqrt{2}, 2(3+1)) */
    private static final class Parser {
        final String s;
        final java.util.Map<Character, Double> vars;
        int pos;

        Parser(String s, java.util.Map<Character, Double> vars) {
            this.s = s;
            this.vars = vars;
        }

        boolean variable() {
            return vars != null && pos < s.length() && vars.containsKey(s.charAt(pos));
        }

        double expr() {
            double v = term();
            while (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                char op = s.charAt(pos++);
                double r = term();
                v = op == '+' ? v + r : v - r;
            }
            return v;
        }

        double term() {
            double v = power();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '*' || c == '/') {
                    pos++;
                    double r = power();
                    v = c == '*' ? v * r : v / r;
                } else if (startsFactor()) {
                    v *= power();
                } else {
                    break;
                }
            }
            return v;
        }

        boolean startsFactor() {
            char c = s.charAt(pos);
            return Character.isDigit(c) || c == 'π' || c == '(' || c == '{' || s.startsWith("\\frac", pos) || s.startsWith("\\sqrt", pos)
                    || variable();
        }

        double power() {
            double v = unary();
            if (pos < s.length() && s.charAt(pos) == '^') {
                pos++;
                v = Math.pow(v, unary());
            }
            return v;
        }

        double unary() {
            if (pos < s.length() && s.charAt(pos) == '-') {
                pos++;
                return -unary();
            }
            if (pos < s.length() && s.charAt(pos) == '+') {
                pos++;
                return unary();
            }
            return atom();
        }

        double atom() {
            if (pos >= s.length()) {
                throw new IllegalArgumentException();
            }
            char c = s.charAt(pos);
            if (c == '(' || c == '{') {
                pos++;
                double v = expr();
                expect(c == '(' ? ')' : '}');
                return v;
            }
            if (c == 'π') {
                pos++;
                return Math.PI;
            }
            if (variable()) {
                return vars.get(s.charAt(pos++));
            }
            if (s.startsWith("\\frac", pos)) {
                pos += 5;
                double n = group();
                double d = group();
                return n / d;
            }
            if (s.startsWith("\\sqrt", pos)) {
                pos += 5;
                return Math.sqrt(group());
            }
            int start = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                throw new IllegalArgumentException();
            }
            return Double.parseDouble(s.substring(start, pos));
        }

        double group() {
            if (pos < s.length() && s.charAt(pos) == '{') {
                pos++;
                double v = expr();
                expect('}');
                return v;
            }
            // \frac12 처럼 한 글자
            if (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                return Double.parseDouble(String.valueOf(s.charAt(pos++)));
            }
            throw new IllegalArgumentException();
        }

        void expect(char c) {
            if (pos >= s.length() || s.charAt(pos) != c) {
                throw new IllegalArgumentException();
            }
            pos++;
        }
    }
}
