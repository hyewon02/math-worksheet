package com.mathworksheet.problem.quality;

/**
 * 책의 난이도 표시 → 상·중·하(설계서 5장 A-8, 출판사 설정의 기본 변환표).
 * 점 3개짜리 1 하·2 중·3 상, 점 5개짜리 1~2 하·3 중·4~5 상, 구역 기초/기본/도전·실력 = 하/중/상.
 */
public final class DifficultyMarks {

    private DifficultyMarks() {
    }

    /** @return 하·중·상, 표시가 없으면 null */
    public static String level(String mark, String section) {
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
