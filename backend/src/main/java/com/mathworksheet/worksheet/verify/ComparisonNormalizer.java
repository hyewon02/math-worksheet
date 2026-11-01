package com.mathworksheet.worksheet.verify;

import java.util.regex.Pattern;

/**
 * 역변환 비교용 정규화(설계서 8장 "검증" 5). <b>비교에만 쓰고 저장하지 않는다</b>(CLAUDE.md 금지 사항).
 * <p>
 * 규칙은 설계서 8장 목록에 적힌 것뿐이다: 공백(폭 없는 공백 포함) 제거, {@code \dfrac}→{@code \frac},
 * cases 환경, {@code \left}/{@code \right} 제거, 불필요한 중괄호 제거, 그리고 2026-10-31 사용자 승인으로 더한
 * {@code \mathrm} 제거(바로 선 글자), 수식 안 {@code ~} ≡ 공백, {@code \bigtriangleup} ≡ {@code \triangle},
 * 2026-11-01 사용자 승인으로 더한 호 {@code \overset{⏜}} ≡ {@code \overparen}, 직선 {@code \overset{\overleftrightarrow{}}} ≡
 * {@code \overleftrightarrow}, {@code \stackrel} ≡ {@code \overset}.
 * 비교가 실패한다고 규칙을 늘리지 않는다. 늘리려면 사용자 확인을 받고 설계서 목록에도 적는다.
 */
public final class ComparisonNormalizer {

    /** U+200B: Pandoc이 수식으로 끝나는 표 칸 뒤에 붙인다(2026-10-06 사용자 승인) */
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0\\u200B]+");
    /**
     * Word 수식에는 cases가 없어 Pandoc이 {@code \left\{ \begin{matrix}…\end{matrix} \right.\ }로 돌려준다
     * (2026-10-06 사용자 승인). 비교 전에 원래 모양으로 되돌린다.
     */
    private static final Pattern MATRIX_CASES = Pattern.compile(
            "\\\\left\\\\\\{\\s*\\\\begin\\{matrix}(.*?)\\\\end\\{matrix}\\s*\\\\right\\.(\\\\ )?", Pattern.DOTALL);
    private static final Pattern DFRAC = Pattern.compile("\\\\dfrac(?![a-zA-Z])");
    private static final Pattern LEFT_RIGHT = Pattern.compile("\\\\(left|right)(?![a-zA-Z])");
    /** 글자 하나만 감싼 중괄호. {@code \{}처럼 이스케이프된 괄호는 제외 */
    private static final Pattern SINGLE_CHAR_GROUP = Pattern.compile("(?<!\\\\)\\{([^{}\\\\])}");

    /**
     * Pandoc의 docx 읽기는 Word의 바로 선 글자(m:sty p)를 {@code \mathrm}으로 되살리지 못한다(Word에는 바르게 들어감을 확인,
     * 2026-10-31 사용자 승인). 비교할 때만 {@code \mathrm{X}} ≡ X, 중괄호 없는 {@code \mathrm X}·{@code \mathrmA} ≡ 그 글자.
     */
    private static final Pattern MATHRM_GROUP = Pattern.compile("\\\\mathrm\\s*\\{([^{}]*)}(\\s*[\\^_])?");
    private static final Pattern MATHRM_CHAR = Pattern.compile("\\\\mathrm\\s*([^\\s{}\\\\])");
    /**
     * 수식 안 띄어쓰기 기호 {@code ~}·{@code \ } ≡ 공백(2026-10-31 사용자 승인). Word를 거치면 {@code ~}가 {@code \ }로 돌아온다.
     * {@code \~}와 줄바꿈 {@code \\} 뒤 공백은 제외
     */
    private static final Pattern TILDE = Pattern.compile("(?<!\\\\)~|(?<!\\\\)\\\\ ");
    /** {@code \bigtriangleup} ≡ {@code \triangle}: Word를 거치면 △가 \bigtriangleup으로 돌아온다(2026-10-31 사용자 승인) */
    private static final Pattern BIGTRIANGLEUP = Pattern.compile("\\\\bigtriangleup(?![a-zA-Z])");
    /**
     * 호 {@code \overparen{X}} ≡ {@code \overset{⏜}{X}}: Word를 거치면 호가 위 괄호 글자(U+23DC, 둥근 호)를 얹은 모양으로 돌아온다
     * (11-01 사용자 승인). 직선인 {@code \overline}과는 같게 보지 않는다.
     */
    private static final Pattern OVERSET_ARC = Pattern.compile("\\\\overset\\s*\\{\\s*⏜\\s*}");
    /**
     * 직선 {@code \overleftrightarrow{X}} ≡ {@code \overset{\overleftrightarrow{}}{X}}: Word에는 양쪽 화살표(U+20E1)가 바르게
     * 들어가는데 Pandoc docx 읽기가 이렇게 돌려준다(11-01 사용자 승인). 반직선·선분과는 같게 보지 않는다.
     */
    private static final Pattern OVERSET_LEFTRIGHT = Pattern.compile("\\\\overset\\s*\\{\\s*\\\\overleftrightarrow\\s*\\{\\s*}\\s*}");
    /** {@code \stackrel{a}{b}} ≡ {@code \overset{a}{b}}: 위에 글자를 얹는 같은 기호(11-01 사용자 승인) */
    private static final Pattern STACKREL = Pattern.compile("\\\\stackrel(?![a-zA-Z])");

    private ComparisonNormalizer() {
    }

    public static String text(String s) {
        return WHITESPACE.matcher(s).replaceAll("");
    }

    public static String math(String latex) {
        String s = MATRIX_CASES.matcher(latex).replaceAll(m ->
                java.util.regex.Matcher.quoteReplacement("\\begin{cases}" + m.group(1) + "\\end{cases}"));
        String before;
        do {
            before = s;
            // 뒤에 첨자가 붙으면 첨자가 묶음 전체에 걸리므로 중괄호는 남긴다: \mathrm{~cm}^{3} ≡ {~cm}^{3}
            s = MATHRM_GROUP.matcher(s).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(
                    m.group(2) == null ? m.group(1) : "{" + m.group(1) + "}" + m.group(2)));
        } while (!s.equals(before));
        s = MATHRM_CHAR.matcher(s).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(m.group(1)));
        s = TILDE.matcher(s).replaceAll(" ");
        s = BIGTRIANGLEUP.matcher(s).replaceAll("\\\\triangle");
        s = OVERSET_ARC.matcher(s).replaceAll("\\\\overparen");
        s = OVERSET_LEFTRIGHT.matcher(s).replaceAll("\\\\overleftrightarrow");
        s = STACKREL.matcher(s).replaceAll("\\\\overset");
        s = DFRAC.matcher(s).replaceAll("\\\\frac");
        s = LEFT_RIGHT.matcher(s).replaceAll("");
        s = WHITESPACE.matcher(s).replaceAll("");
        String previous;
        do {
            previous = s;
            s = SINGLE_CHAR_GROUP.matcher(s).replaceAll("$1");
        } while (!s.equals(previous));
        return s;
    }
}
