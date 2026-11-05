package com.mathworksheet.problem.quality;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.answer.FinalAnswer;

/**
 * 등록 때 붙이는 "확인 필요" 규칙(설계서 5장 A-10, 11-03). 문제 합쳐짐·옆 칼럼 섞임·정답 없음·소문항과 답 개수 다름을 찾는다.
 * 본문·정답은 읽기만 한다. 표시만 하고 고치거나 나누는 것은 선생님이 한다(절대 원칙 1).
 * 기준 값은 샘플 217문제로 쟀다: 합쳐짐 1건·칼럼 1건 모두 실제 오류, 답 개수 5건.
 */
public final class ProblemChecks {

    public static final String MERGED = "두 문제가 합쳐졌을 수 있음(나누기로 고치기)";
    public static final String MIXED = "옆 칼럼 글이 섞였을 수 있음";
    public static final String NO_ANSWER = "정답 없음";

    /** 수식·표시 구간(글자 수를 셀 때 뺀다) */
    private static final Pattern MATH = Pattern.compile("(?s)\\\\\\(.*?\\\\\\)|\\\\\\[.*?\\\\\\]");
    /** 줄 끝이 질문·지시로 끝남 */
    private static final Pattern ASK = Pattern.compile("(시오|것은|인가|구하여라|말하여라)[.?)\\s]*$");
    /** 하위 문항·단서·보기 줄은 둘째 질문으로 보지 않는다 */
    private static final Pattern ITEM_LINE = Pattern.compile("^(\\(\\d+\\)|（\\d+）|\\(단|[⑴-⒇①-⑳]|[ㄱ-ㅎᄀ-ᄒ]\\.)");
    /** 둘째 질문 줄의 최소 글자 수(짧은 줄이 잘못 걸리지 않게) */
    private static final int SECOND_ASK_MIN = 15;
    /** 수식을 뺀 본문이 이보다 길면 옆 글이 섞였을 가능성이 크다(샘플 217문제 중 322자 한 건, 그다음은 이 아래) */
    private static final int LONG_BODY = 260;

    private ProblemChecks() {
    }

    /**
     * 본문·정답을 보고 붙일 사유들.
     *
     * @param subQuestions 하위 문항 수(없으면 0)
     */
    public static List<String> reasons(String body, String answer, int subQuestions) {
        List<String> out = new ArrayList<>();
        if (merged(body)) {
            out.add(MERGED);
        }
        if (mixedColumn(body)) {
            out.add(MIXED);
        }
        if (answer == null || answer.isBlank()) {
            out.add(NO_ANSWER);
        } else if (subQuestions >= 2 && answerNumbers(answer) <= 1) {
            out.add("소문항은 " + subQuestions + "개인데 답이 하나뿐임(정답 확인)");
        }
        return out;
    }

    /** 그림이 차지할 수 있는 단 너비 비율, 그림 속 글자의 최소 크기(설계서 9장) */
    private static final double MAX_FIGURE_RATIO = 0.8;
    private static final double MIN_FIGURE_TEXT_PT = 8;

    /**
     * 단 너비에 맞춰 줄였을 때 그림 속 글자가 너무 작아지면 사유를 돌려준다. 줄이지 않거나 글자 정보가 없으면 null.
     *
     * @param minTextPt 원본에서 그림 속 가장 작은 글자 크기(pt, PDF 글자 층). 글자가 그림으로 된 경우 null
     */
    public static String figureTextTooSmall(double widthCm, Double minTextPt, double columnCm) {
        double max = columnCm * MAX_FIGURE_RATIO;
        if (minTextPt == null || widthCm <= max) {
            return null;
        }
        double after = minTextPt * max / widthCm;
        return after < MIN_FIGURE_TEXT_PT ? String.format("그림을 줄여 글자가 작아짐(약 %.0fpt): 인쇄 확인", after) : null;
    }

    /** 질문으로 끝난 줄 뒤에 또 질문으로 끝나는 긴 줄이 있다 */
    static boolean merged(String body) {
        int asks = 0;
        boolean second = false;
        for (String raw : plain(body).split("\n")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("[그림") || !ASK.matcher(line).find()) {
                continue;
            }
            asks++;
            if (asks >= 2 && line.length() >= SECOND_ASK_MIN && !ITEM_LINE.matcher(line).find()) {
                second = true;
            }
        }
        return second;
    }

    static boolean mixedColumn(String body) {
        String text = plain(body);
        return text.contains("출처:") || text.contains("[출처") || text.replaceAll("\\s", "").length() > LONG_BODY;
    }

    /** 정답 속 서로 다른 하위 문항 번호 수 */
    static int answerNumbers(String answer) {
        return FinalAnswer.subAnswers(answer);
    }

    private static String plain(String body) {
        return body == null ? "" : MATH.matcher(body).replaceAll("M");
    }
}
