package com.mathworksheet.problem.quality;

import java.util.regex.Pattern;

/**
 * 단순 문제 규칙 판정(설계서 5장 B "단순 문제"): O/X로 답하는 문제, 빈칸에 용어·기호만 채우는 문제.
 * 규칙으로 못 잡은 것은 AI 분류의 판정을 함께 쓴다. 본문은 읽기만 한다.
 */
public final class SimpleRule {

    private static final Pattern OX = Pattern.compile("옳으면\\s*[○◯O]|[○◯O]\\s*표|[○◯O]\\s*,\\s*[×X]\\s*(로|를|표)");
    private static final Pattern BLANK_TERM = Pattern.compile("(□|\\(\\s*\\)|안)에\\s*알맞은\\s*(말|용어|기호|것)");

    private SimpleRule() {
    }

    public static boolean isSimple(String body) {
        return body != null && (OX.matcher(body).find() || BLANK_TERM.matcher(body).find());
    }
}
