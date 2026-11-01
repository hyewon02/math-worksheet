package com.mathworksheet.worksheet.manuscript;

/**
 * 원고 조립 때 본문에 붙이는 이스케이프(docs/manuscript-format.md "조립 규칙").
 * <p>
 * 수식 구간 밖의 {@code <}, {@code >} 앞에만 {@code \}를 붙인다. 붙이지 않으면 {@code <보기>}가 HTML 태그로 읽혀
 * 사라진다. 수식({@code \(...\)}, {@code \[...\]}) 안에 붙이면 LaTeX가 깨지므로 건드리지 않는다.
 * 글자를 고치는 것이 아니라 Pandoc이 글자 그대로 읽게 하는 표시이며, 역변환 결과는 원래 글자와 같다.
 */
public final class ManuscriptEscaper {

    private ManuscriptEscaper() {
    }

    public static String escape(String text) {
        return escape(text, false);
    }

    /**
     * 본문·보기·공통 지문·정답·해설·채점 기준용(원고 조립의 모든 글): {@link #escape(String)}에 더해, 수식 밖 줄 맨 앞의 번호 목록 표시("(1)", "1)", "1.", "a)" 등)의
     * 닫는 기호 앞에 {@code \}를 붙인다. 붙이지 않으면 하위 문항 정답 "(1) 27개"가 Pandoc 번호 목록이 되어 "(1)" 글자가 사라진다.
     * {@code \)}, {@code \.}는 Pandoc이 글자 그대로 읽으므로 역변환 결과는 원래 글자와 같다.
     */
    public static String escapeLines(String text) {
        return escape(text, true);
    }

    /**
     * 회차 제목·유형 이름용(선생님이 쓰거나 고른 배치 글자, 원본 본문이 아님): 한 줄로 모으고(줄바꿈·연속 공백 → 공백 하나)
     * 수식 밖의 ASCII 문장 부호 앞에 역슬래시를 붙인다. "# …", "* …", "[…]" 같은 글자가 제목·목록·링크로 읽히지 않고
     * Pandoc이 글자 그대로 읽는다. 수식({@code \(...\)}) 안은 그대로 둔다.
     * <p>
     * 예외: 괄호 {@code ( )}는 그대로 두고(역슬래시를 붙이면 수식 표시가 된다), 대괄호 {@code [ ]}는 HTML 문자 참조
     * {@code &#91; &#93;}로 쓴다. 맨 앞 "(1) …", "1) …"은 본문과 같이 닫는 괄호 앞에만 역슬래시를 붙여 번호 목록이 되지 않게 한다.
     */
    public static String escapeLabel(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        StringBuilder out = new StringBuilder(line.length() + 8);
        int i = 0;
        java.util.regex.Matcher marker = LABEL_LIST_MARKER.matcher(line);
        if (marker.lookingAt()) {
            out.append(line, 0, marker.end()).append("\\)");
            i = marker.end() + 1;
        }
        while (i < line.length()) {
            if (line.startsWith("\\(", i) || line.startsWith("\\[", i)) {
                String closing = line.startsWith("\\(", i) ? "\\)" : "\\]";
                int end = line.indexOf(closing, i + 2);
                if (end > 0) {
                    out.append(line, i, end + 2);
                    i = end + 2;
                    continue;
                }
            }
            char c = line.charAt(i);
            if (c == '[' || c == ']') {
                out.append(c == '[' ? "&#91;" : "&#93;");
                i++;
                continue;
            }
            if (c < 128 && "!\"#$%&'*+,-./:;<=>?@\\^_`{|}~".indexOf(c) >= 0) {
                out.append('\\');
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** 회차 제목·유형 이름 맨 앞의 번호 목록 표시("(1)", "1)", "a)") — 닫는 괄호 바로 앞까지 */
    private static final java.util.regex.Pattern LABEL_LIST_MARKER =
            java.util.regex.Pattern.compile("\\(?(?:[0-9]+|[ivxlcdmIVXLCDM]+|[A-Za-z])(?=\\)(?: |$))");

    /** 줄 맨 앞 번호 목록 표시: 여는 괄호(선택) + 숫자·로마 숫자·영문 한 글자 + 닫는 기호, 뒤는 공백이나 줄 끝 */
    private static final java.util.regex.Pattern LIST_MARKER =
            java.util.regex.Pattern.compile("[ \\t]*\\(?(?:[0-9]+|[ivxlcdmIVXLCDM]+|[A-Za-z]|#)(?=[.)](?:[ \\t]|\\r?\\n|$))");

    private static String escape(String text, boolean lineStarts) {
        StringBuilder out = new StringBuilder(text.length() + 8);
        String closing = null;
        int i = 0;
        java.util.regex.Matcher marker = LIST_MARKER.matcher(text);
        int environments = 0;   // \begin{…} 안(LaTeX 표 등)은 원문 그대로 Pandoc이 읽으므로 번호 표시를 건드리지 않는다
        while (i < text.length()) {
            if (closing == null && text.startsWith("\\begin{", i)) {
                environments++;
            } else if (closing == null && text.startsWith("\\end{", i)) {
                environments = Math.max(0, environments - 1);
            }
            if (lineStarts && closing == null && environments == 0 && (i == 0 || text.charAt(i - 1) == '\n')
                    && marker.region(i, text.length()).lookingAt()) {
                out.append(text, i, marker.end()).append('\\').append(text.charAt(marker.end()));
                i = marker.end() + 1;
                continue;
            }
            if (closing == null) {
                if (text.startsWith("\\(", i) || text.startsWith("\\[", i)) {
                    closing = text.startsWith("\\(", i) ? "\\)" : "\\]";
                    out.append(text, i, i + 2);
                    i += 2;
                    continue;
                }
                char c = text.charAt(i);
                // 이미 \< 로 적힌 것은 두 번 붙이지 않는다
                if ((c == '<' || c == '>') && (i == 0 || text.charAt(i - 1) != '\\')) {
                    out.append('\\');
                }
                out.append(c);
                i++;
            } else {
                if (text.startsWith(closing, i)) {
                    out.append(closing);
                    i += 2;
                    closing = null;
                } else {
                    out.append(text.charAt(i));
                    i++;
                }
            }
        }
        return out.toString();
    }
}
