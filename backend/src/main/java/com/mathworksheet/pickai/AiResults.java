package com.mathworksheet.pickai;

import java.time.LocalDateTime;
import java.util.List;

import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;

/**
 * AI 결과를 문제에 반영하는 규칙. AI가 새로 쓴 것(요약, AI가 쓴 채점 기준)은 기록을 남겨 원본과 구분하고,
 * 판단 결과(풀이 불일치, 본문 다름)는 확인 필요로만 남긴다. 본문·보기·정답지 정답은 바꾸지 않는다(절대 원칙 1·2).
 */
public final class AiResults {

    /** 해설 요약을 못 만들었을 때 해설 자리에 쓸 원래 풀이 앞부분 길이 */
    static final int SOURCE_EXCERPT = 300;

    private AiResults() {
    }

    public static void applySummary(Problem p, AiTasks.Summary s) {
        p.setExplanationSummary(s.summary());
        p.appendAiLog(log("SUMMARY", cut(s.summary(), 60)));
        if (p.isEssay() && (p.getRubric() == null || p.getRubric().isBlank()) && !s.rubric().isBlank()) {
            // 정답지에 채점 기준이 없을 때만 AI가 쓴 기준(원본과 구분: AI 기록에 남김)
            p.setRubric(s.rubric());
            p.appendAiLog(log("SUMMARY", "채점 기준은 AI가 씀"));
        }
        if (s.metaTalk()) {
            p.flag("해설 요약에 원문 이야기가 섞임(요약 확인)");
        }
    }

    /** 정답을 보여 주지 않고 풀게 해서 정답지 답과 다르면 확인 필요(10-29 사용자 승인, 그림 문제는 11-03 결정으로 그림을 함께) */
    public static void applySolved(Problem p, AiTasks.Solved s) {
        boolean same;
        if (p.getType() == ProblemType.CHOICE) {
            int want = "①②③④⑤".indexOf(p.getAnswer().strip().charAt(0)) + 1;
            same = want > 0 && want == s.choiceAnswer();
        } else {
            same = AnswerCompare.compare(p.getAnswer(), s.joinedAnswer()).same();
        }
        p.appendAiLog(log("SOLVE", (same ? "같음" : "다름") + ": " + cut(s.joinedAnswer(), 60)));
        if (!same) {
            p.flag("정답지 답과 AI 풀이가 다름(정답 확인)");
        }
    }

    /** 다른 곳이 있으면 확인 필요만. AI가 읽은 원본 글은 사유로 보여 줄 뿐 본문에 쓰지 않는다 */
    public static void applyBodyCheck(Problem p, AiTasks.BodyCheck c, String model) {
        List<AiTasks.BodyDiff> diffs = real(c.diffs());
        if (c.same() || diffs.isEmpty()) {
            p.appendAiLog(log("BODY_CHECK", "같음 (" + model + ")" + (c.diffs().isEmpty() ? "" : " 띄어쓰기만 다른 " + c.diffs().size() + "곳 무시")));
            return;
        }
        AiTasks.BodyDiff d = diffs.getFirst();
        String what = d.kind() + ": 원본 '" + cut(d.original(), 30) + "' / 저장 '" + cut(d.stored(), 30) + "'";
        p.appendAiLog(log("BODY_CHECK", "다름 " + diffs.size() + "곳 (" + model + ") " + what));
        p.flag("본문이 원본과 다를 수 있음(AI " + what + (diffs.size() > 1 ? " 외 " + (diffs.size() - 1) + "곳" : "") + ")");
    }

    /**
     * 지시문에서 다르다고 보지 말라고 한 띄어쓰기 차이와, 원본과 저장 글이 똑같은 "차이"를 뺀다(11-07 시험: 잘못된 경고의 대부분).
     * AI 답만 거르고 본문은 보지 않는다
     */
    static List<AiTasks.BodyDiff> real(List<AiTasks.BodyDiff> diffs) {
        return diffs.stream().filter(d -> !squash(d.original()).equals(squash(d.stored()))).toList();
    }

    private static String squash(String s) {
        return s == null ? "" : s.replaceAll("\\s+", "");
    }

    /** 해설 요약이 없을 때 해설 자리에 쓸 정답지 풀이 앞부분(원문 그대로) */
    public static String sourceExcerpt(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        String s = source.strip();
        if (s.length() <= SOURCE_EXCERPT) {
            return s;
        }
        // 줄 끝에서 자르고, 줄이 길면 글자 수로 자르되 수식 \( … \) 중간이면 수식 앞에서 자른다
        int cutAt = s.lastIndexOf('\n', SOURCE_EXCERPT);
        if (cutAt < SOURCE_EXCERPT / 3) {
            cutAt = SOURCE_EXCERPT;
            String head = s.substring(0, cutAt);
            int open = head.lastIndexOf("\\(");
            if (open >= 0 && head.indexOf("\\)", open) < 0) {
                cutAt = open;
            }
        }
        return s.substring(0, cutAt).strip() + " …";
    }

    static String log(String purpose, String text) {
        return LocalDateTime.now().withNano(0) + " " + purpose + " " + text;
    }

    static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        String one = s.replace('\n', ' ').strip();
        return one.length() > max ? one.substring(0, max) + "…" : one;
    }
}
