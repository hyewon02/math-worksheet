package com.mathworksheet.ai.eval;

import com.mathworksheet.ai.task.AiTasks.ProblemInput;

/**
 * 평가용 문제 하나(1단계 결과 파일 split·answers에서 읽음).
 *
 * @param set        결과 폴더 이름(출판사·단원)
 * @param bookMark   책의 난이도 표시 원문(●●○, 기초 문제 …), 없으면 null
 * @param bookLevel  책 표시를 상·중·하로 바꾼 값(출판사 설정 기본 변환표), 없으면 null
 * @param ruleAnswer 1단계 규칙으로 뽑은 최종 답, 없으면 null
 */
public record EvalProblem(String set, String id, int page, String section, int number, String label, String body,
                          String bookMark, String bookLevel, boolean essay, boolean choice, int subQuestions,
                          boolean hasFigure, String ruleAnswer, String explanation, String rubric) {

    public ProblemInput input(String answer) {
        return new ProblemInput(id, body, answer, explanation, essay, choice, subQuestions, rubric);
    }

    public String head() {
        String one = body.replaceAll("\\s+", " ").strip();
        return one.length() > 70 ? one.substring(0, 70) + "…" : one;
    }

    /** 설계서 5장 A-8 기본 변환표: 점 3개짜리 1 하·2 중·3 상, 점 5개짜리 1~2 하·3 중·4~5 상, 기초/기본/도전·실력 = 하/중/상 */
    static String level(String mark, String section) {
        String m = mark == null ? "" : mark;
        long filled = m.chars().filter(c -> c == '●').count();
        long total = m.chars().filter(c -> c == '●' || c == '○').count();
        if (total == 3 && filled >= 1) {
            return filled == 1 ? "하" : filled == 2 ? "중" : "상";
        }
        if (total == 5 && filled >= 1) {
            return filled <= 2 ? "하" : filled == 3 ? "중" : "상";
        }
        String s = (m + " " + (section == null ? "" : section)).replaceAll("\\s", "");
        if (s.contains("기초")) {
            return "하";
        }
        if (s.contains("기본")) {
            return "중";
        }
        if (s.contains("도전") || s.contains("실력")) {
            return "상";
        }
        return null;
    }
}
