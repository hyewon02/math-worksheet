package com.mathworksheet.pdf.answer;

import java.util.List;

/** 정답 매칭 결과를 사람이 훑어보는 표로 */
public final class AnswerReport {

    private AnswerReport() {
    }

    public static String markdown(String file, List<AnswerEntry> entries, List<AnswerMatcher.Match> matches) {
        long found = matches.stream().filter(AnswerMatcher.Match::found).count();
        long extracted = matches.stream().filter(m -> m.finalAnswer().answer() != null).count();
        StringBuilder md = new StringBuilder("# 정답 매칭: ").append(file).append("\n\n")
                .append(String.format("- 문제 %d개, 정답 찾음 %d, 최종 답 규칙으로 뽑음 %d, 정답지 답 %d개%n%n", matches.size(), found,
                        extracted, entries.size()))
                .append("| 쪽 | 인쇄 | 구역 | 번호 | 정답지 머리 | 짧은 답 | 풀이 | 최종 답 | 방법 | 확인 필요 |\n")
                .append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (AnswerMatcher.Match m : matches) {
            var p = m.problem();
            AnswerEntry any = m.quick() != null ? m.quick() : m.explanation();
            md.append(String.format("| %d | %s | %s | %s | %s | %s | %s | %s | %s | %s |%n", p.page(),
                    p.printedPage() == null ? "" : p.printedPage(), cell(p.section()), p.label(),
                    any == null ? "" : cell(any.head()), m.quick() == null ? "" : cell(cut(m.quick().text(), 30)),
                    m.explanation() == null ? "" : cell(cut(m.explanation().text(), 40)),
                    m.finalAnswer().answer() == null ? "" : cell(m.finalAnswer().answer()), m.finalAnswer().method(),
                    cell(String.join("; ", m.issues()))));
        }
        md.append("\n## 정답지에서 읽은 답\n\n| 정답 쪽 | 머리 | 쪽 범위 | 번호 | 짧음 | 답 | 채점 기준 | 확인 필요 |\n")
                .append("| --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (AnswerEntry e : entries) {
            md.append(String.format("| %d | %s | %d~%d | %s | %s | %s | %s | %s |%n", e.answerPage(), cell(e.name()), e.pageFrom(),
                    e.pageTo(), e.label(), e.quick() ? "예" : "", cell(cut(e.text(), 50)), e.rubric() == null ? "" : "있음",
                    cell(String.join("; ", e.issues()))));
        }
        return md.toString();
    }

    private static String cut(String s, int n) {
        String t = s.replace("\n", " ⏎ ");
        return t.length() > n ? t.substring(0, n) + "…" : t;
    }

    private static String cell(String s) {
        return s == null ? "" : s.replace("|", "/").replace("\n", " ⏎ ");
    }
}
