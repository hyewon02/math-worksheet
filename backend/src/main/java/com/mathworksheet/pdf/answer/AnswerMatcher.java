package com.mathworksheet.pdf.answer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.SectionRules;

/**
 * 문제와 정답지 답을 "구역 + 쪽 범위 + 번호"로 짝짓는다(설계서 5장 A-6, 14장 결정).
 * <p>
 * 짝의 조건: 번호가 같고, 문제의 인쇄 쪽이 정답지 머리의 쪽 범위 안에 있다. 후보가 여럿이면 "문제 N"끼리, 구역 이름이 닮은 것을
 * 앞세운다. 같은 번호의 짧은 답(빠른 정답)과 풀이가 함께 있으면 둘 다 붙이고 최종 답이 같은지 본다.
 */
public final class AnswerMatcher {

    /**
     * @param quick       빠른 정답(짧은 답) 원문
     * @param explanation 풀이 원문
     * @param finalAnswer 최종 답(원문 일부)
     */
    public record Match(ExtractedProblem problem, AnswerEntry quick, AnswerEntry explanation, FinalAnswer.Result finalAnswer,
                        List<String> issues) {

        public boolean found() {
            return quick != null || explanation != null;
        }
    }

    private AnswerMatcher() {
    }

    public static List<Match> match(List<ExtractedProblem> problems, List<AnswerEntry> entries) {
        List<Match> out = new ArrayList<>();
        // 문제 구역의 가장 큰 번호: 같은 머리 안에 묶음이 여럿이면(O, X 답과 문제 답) 이 번호까지 있는 묶음을 고른다
        Map<String, Integer> blockMax = new HashMap<>();
        for (ExtractedProblem p : problems) {
            blockMax.merge(blockKey(p), p.number(), Math::max);
        }
        Map<String, Integer> seriesMax = new HashMap<>();
        for (AnswerEntry e : entries) {
            seriesMax.merge(seriesKey(e), e.number(), Math::max);
        }
        for (ExtractedProblem p : problems) {
            List<String> issues = new ArrayList<>();
            if (p.printedPage() == null) {
                out.add(new Match(p, null, null, new FinalAnswer.Result(null, FinalAnswer.Method.NONE),
                        List.of("인쇄 쪽 번호를 몰라 정답을 찾을 수 없음")));
                continue;
            }
            boolean labeled = "문제".equals(p.section());
            int need = blockMax.getOrDefault(blockKey(p), p.number());
            List<AnswerEntry> all = entries.stream()
                    .filter(e -> e.number() == p.number() && e.covers(p.printedPage())).toList();
            // 답 글자 없이 번호만 있는 줄(표 칸이 따로 읽힌 경우)은 다른 후보가 있으면 쓰지 않는다
            List<AnswerEntry> filled = all.stream().filter(e -> !e.text().isBlank() || e.rubric() != null).toList();
            List<AnswerEntry> covering = filled.isEmpty() ? all : filled;
            List<AnswerEntry> complete = covering.stream()
                    .filter(e -> seriesMax.getOrDefault(seriesKey(e), 0) >= need)
                    .toList();
            List<AnswerEntry> candidates = (complete.isEmpty() ? covering : complete).stream()
                    .sorted(Comparator.comparingInt((AnswerEntry e) -> score(e, p, labeled))
                            // 가장 가까운 앞쪽 머리(쪽 범위가 겹치면 뒤에 시작한 머리: 익힘책 276쪽보다 277쪽)
                            .thenComparingInt(AnswerEntry::pageFrom)
                            // 같은 머리에 묶음이 여럿이면 번호가 더 많은 묶음(O, X 답 1~5보다 문제 답 1~11)
                            .thenComparingInt(e -> seriesMax.getOrDefault(seriesKey(e), 0)).reversed())
                    .toList();
            if (candidates.isEmpty()) {
                out.add(new Match(p, null, null, new FinalAnswer.Result(null, FinalAnswer.Method.NONE),
                        List.of("정답을 못 찾음")));
                continue;
            }
            AnswerEntry best = candidates.getFirst();
            // 같은 머리·같은 묶음의 같은 번호: 짧은 답과 풀이
            List<AnswerEntry> same = candidates.stream()
                    .filter(e -> seriesKey(e).equals(seriesKey(best))).toList();
            AnswerEntry quick = same.stream().filter(AnswerEntry::quick).findFirst().orElse(null);
            AnswerEntry explanation = same.stream().filter(e -> !e.quick()).findFirst().orElse(null);
            // 빠른 정답 목록 뒤에 서술형 풀이만 다시 나오는 책: 같은 머리의 다른 묶음에서 짝을 찾는다. 답이 맞물릴 때만(O, X 묶음이 끼지 않게)
            List<AnswerEntry> sameHead = covering.stream()
                    .filter(e -> e.head().equals(best.head()) && e.pageFrom() == best.pageFrom() && e.series() != best.series()).toList();
            if (explanation == null && quick != null) {
                String shortAnswer = quick.text();
                explanation = sameHead.stream().filter(e -> !e.quick() && agrees(shortAnswer, e.text())).findFirst().orElse(explanation);
            } else if (quick == null && explanation != null) {
                String full = explanation.text();
                quick = sameHead.stream().filter(e -> e.quick() && agrees(e.text(), full)).findFirst().orElse(quick);
            }
            if (candidates.stream().anyMatch(e -> !e.head().equals(best.head()) && score(e, p, labeled) == score(best, p, labeled)
                    && e.pageFrom() == best.pageFrom())) {
                issues.add("정답 후보가 여러 구역에 있음");
            }
            FinalAnswer.Result fromQuick = quick == null ? null : FinalAnswer.extract(quick.text());
            FinalAnswer.Result fromExplanation = explanation == null ? null : FinalAnswer.extract(explanation.text());
            FinalAnswer.Result result = fromQuick != null && fromQuick.answer() != null ? fromQuick
                    : fromExplanation != null ? fromExplanation : new FinalAnswer.Result(null, FinalAnswer.Method.NONE);
            // 소문항이 여럿인데 풀이 끝의 값 하나만 뽑았으면 답이 아니다(실물: 소문항 3개 문제의 "120°"). AI 원문 인용으로 넘긴다
            if (result.answer() != null && p.markers().kind() == ExtractedProblem.MarkerKind.SUBQUESTIONS && p.markers().count() >= 2
                    && result.method() != FinalAnswer.Method.SHORT
                    && FinalAnswer.subAnswers(result.answer()) <= 1) {
                result = new FinalAnswer.Result(null, FinalAnswer.Method.NONE);
            }
            if (fromQuick != null && fromQuick.answer() != null && fromExplanation != null && fromExplanation.answer() != null
                    && fromExplanation.method() != FinalAnswer.Method.SHORT
                    && !squash(fromQuick.answer()).contains(squash(fromExplanation.answer()))
                    && !squash(fromExplanation.answer()).contains(squash(fromQuick.answer()))) {
                issues.add("빠른 정답과 풀이의 답이 다름");
            }
            if (result.answer() == null) {
                issues.add("최종 답을 규칙으로 뽑지 못함");
            }
            if (quick != null) {
                issues.addAll(quick.issues());
            }
            if (explanation != null) {
                issues.addAll(explanation.issues());
            }
            out.add(new Match(p, quick, explanation, result, List.copyOf(issues)));
        }
        return out;
    }

    /** 짧은 답이 풀이에 들어 있는가: 숫자가 있으면 숫자가 모두, 없으면 글자가 그대로 */
    static boolean agrees(String shortAnswer, String explanation) {
        if (shortAnswer == null || shortAnswer.isBlank() || explanation == null) {
            return false;
        }
        java.util.Set<String> numbers = new java.util.HashSet<>();
        Matcher all = NUMBER.matcher(explanation);
        while (all.find()) {
            numbers.add(all.group());
        }
        Matcher m = NUMBER.matcher(shortAnswer);
        boolean any = false;
        while (m.find()) {
            any = true;
            if (!numbers.contains(m.group())) {
                return false;
            }
        }
        return any || squash(explanation).contains(squash(shortAnswer));
    }

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private static String seriesKey(AnswerEntry e) {
        return e.head() + "@" + e.pageFrom() + "#" + e.series();
    }

    private static String blockKey(ExtractedProblem p) {
        return p.section() + "@" + p.lesson() + "@" + (p.printedPage() == null ? "?" : p.printedPage() / 4);
    }

    static int score(AnswerEntry e, ExtractedProblem p, boolean labeled) {
        int s = e.explicit() ? 4 : 0;
        boolean entryIsProblem = e.labeled() || e.name().contains("문제") && !SectionRules.key(e.name()).contains("마무리");
        if (labeled == entryIsProblem) {
            s += 2;
        }
        String a = SectionRules.key(e.name());
        String b = SectionRules.key(p.section() == null ? "" : p.section());
        if (!b.isEmpty() && (a.contains(b) || b.contains(a))) {
            s += 1;
        }
        return s;
    }

    private static String squash(String s) {
        return s.replaceAll("[\\s`~]|\\\\mathrm|\\\\[(){}\\[\\]]|[{}]", "");
    }
}
