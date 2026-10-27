package com.mathworksheet.pdf.split;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mathworksheet.pdf.split.PdfProblemSplitter.Result;
import com.mathworksheet.pdf.split.PdfProblemSplitter.Section;

/** 분리 결과를 사람이 훑어보는 표로(개발 확인·구역 표 미리보기) */
public final class SplitReport {

    private SplitReport() {
    }

    public static String markdown(String file, Result r) {
        StringBuilder md = new StringBuilder("# 문제 나누기: ").append(file).append("\n\n");
        long flagged = r.problems().stream().filter(p -> !p.issues().isEmpty()).count();
        md.append("- 문제 ").append(r.problems().size()).append("개, 확인 필요 ").append(flagged).append("개\n\n");

        md.append("## 구역 표(선생님 확인용)\n\n| 구역 | 판정 | 처음 쪽 | 문제 수 |\n| --- | --- | --- | --- |\n");
        Map<String, Section> first = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Section s : r.sections()) {
            first.putIfAbsent(SectionRules.key(s.name()), s);
            counts.merge(SectionRules.key(s.name()), s.problems(), Integer::sum);
        }
        first.forEach((k, s) -> md.append(String.format("| %s | %s | %d | %d |%n", s.name().replace("|", "/"),
                switch (s.kind()) {
                    case EXERCISE -> "뽑기";
                    case ACTIVITY -> "빼기";
                    case LESSON -> "소단원";
                }, s.page(), counts.get(k))));
        md.append("\n## 문제\n\n| 쪽 | 인쇄 | 소단원 | 구역 | 번호 | 보기/하위 | 난이도 | 서술형 | 그림 | 확인 필요 | 본문 앞부분 |\n")
                .append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (ExtractedProblem p : r.problems()) {
            String body = p.body().replace("\n", " ⏎ ").replace("|", "/");
            md.append(String.format("| %d | %s | %s | %s | %s | %s | %s | %s | %d | %s | %s |%n", p.page(),
                    p.printedPage() == null ? "" : p.printedPage(), nz(p.lesson()), nz(p.section()), p.label(),
                    p.markers().kind() + (p.markers().guessed() ? "?" : "") + "(" + p.markers().count() + ")",
                    nz(p.difficulty()), p.essay() ? "예" : "", p.figures().size(), String.join("; ", p.issues()),
                    body.length() > 60 ? body.substring(0, 60) + "…" : body));
        }
        return md.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s.replace("|", "/");
    }
}
