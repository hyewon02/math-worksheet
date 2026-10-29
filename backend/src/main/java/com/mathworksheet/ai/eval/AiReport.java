package com.mathworksheet.ai.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.CachedLlmClient;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.eval.AiEval.Item;
import com.mathworksheet.ai.eval.AiEval.Run;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.ai.task.AiTasks.Typed;

/** 2단계 측정 리포트: summary.md, 선생님 확인용 review-types.md·review-variants.md */
public final class AiReport {

    private static final List<String> LEVELS = List.of("하", "중", "상");

    private AiReport() {
    }

    /** 라벨(1단계, 사람 확인 안 함)의 답: 결과 폴더 → (쪽:번호:본문 문제 여부) → 답 */
    public static Map<String, String> labelAnswers(Path labelsDir, List<String> sets) {
        Map<String, String> out = new LinkedHashMap<>();
        ObjectMapper json = new ObjectMapper();
        for (String s : sets) {
            Path f = labelsDir.resolve(s + ".json");
            if (!Files.exists(f)) {
                continue;
            }
            try {
                for (JsonNode p : json.readTree(f.toFile()).path("problems")) {
                    if (!p.path("answer").asText().isBlank()) {
                        out.put(s + ":" + p.path("page").asInt() + ":" + p.path("number").asInt() + ":"
                                + "문제".equals(p.path("section").asText()), p.path("answer").asText());
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    static String labelKey(EvalProblem p) {
        return p.set() + ":" + p.page() + ":" + p.number() + ":" + p.label().startsWith("문제");
    }

    public static String summary(Run run, List<EvalProblem> all, Map<String, String> labels, CachedLlmClient.Budget budget,
                                 String runId) {
        StringBuilder md = new StringBuilder("# v2 2단계 AI 품질 측정 (").append(runId).append(")\n\n");
        md.append("- 모델: ");
        AiTasks.models().forEach((k, v) -> md.append(k).append(" ").append(v).append(" · "));
        md.setLength(md.length() - 3);
        md.append("\n- 분류 세트 ").append(run.classified().size()).append("문제, 변형 세트 ").append(run.variants().size())
                .append("문제(그림 없는 문제)\n");
        md.append(String.format("- 이번 실행: 새 호출 %d회, 저장본 %d회, 비용 $%.3f%s%n", budget.calls(), budget.cachedHits(),
                budget.dollars(), run.stoppedBy() == null ? "" : " — **멈춤: " + run.stoppedBy() + "**"));
        md.append("- 라벨(정답 비교용)은 1단계 라벨이라 **사람 확인 안 함**. 난이도 기준은 책의 표시(출판사 설정 기본 변환표)\n\n");

        // 난이도
        md.append("## 1. 난이도(책 표시와 비교)\n\n| 모델 | 비교 수 | 일치 | 한 칸 차이 | 두 칸 차이 |\n| --- | --- | --- | --- | --- |\n");
        Map<String, int[][]> confusion = new LinkedHashMap<>();
        for (String model : List.of(AiTasks.HAIKU, AiTasks.SONNET)) {
            int[][] c = new int[3][3];
            int n = 0;
            int same = 0;
            int near = 0;
            for (Item i : items(run, "분류:" + model)) {
                Object book = i.data().get("book");
                if (book == null || "null".equals(book)) {
                    continue;
                }
                int b = LEVELS.indexOf(book.toString());
                int a = LEVELS.indexOf(i.data().get("difficulty").toString());
                if (a < 0 || b < 0) {
                    continue;
                }
                c[b][a]++;
                n++;
                same += a == b ? 1 : 0;
                near += Math.abs(a - b) == 1 ? 1 : 0;
            }
            confusion.put(model, c);
            md.append(String.format("| %s | %d | %d (%s) | %d | %d |%n", model, n, same, pct(same, n), near, n - same - near));
        }
        for (var e : confusion.entrySet()) {
            md.append("\n").append(e.getKey()).append(" (행: 책, 열: AI)\n\n| 책＼AI | 하 | 중 | 상 |\n| --- | --- | --- | --- |\n");
            for (int b = 0; b < 3; b++) {
                md.append("| ").append(LEVELS.get(b)).append(" | ").append(e.getValue()[b][0]).append(" | ")
                        .append(e.getValue()[b][1]).append(" | ").append(e.getValue()[b][2]).append(" |\n");
            }
        }

        // 유형
        md.append("\n## 2. 유형 분류\n\n");
        run.types().forEach((unit, ts) -> {
            md.append("- ").append(unit).append(": 대표 유형 ").append(ts.size()).append("개\n");
        });
        int both = 0;
        int sameType = 0;
        int sameSub = 0;
        int newTypes = 0;
        for (Item h : items(run, "분류:" + AiTasks.HAIKU)) {
            Item s = find(run, "분류:" + AiTasks.SONNET, h.id());
            if (s == null) {
                continue;
            }
            both++;
            sameType += Objects.equals(h.data().get("type"), s.data().get("type")) ? 1 : 0;
            sameSub += Objects.equals(h.data().get("subUnit"), s.data().get("subUnit")) ? 1 : 0;
            newTypes += Boolean.TRUE.equals(s.data().get("newType")) ? 1 : 0;
        }
        long simple = items(run, "분류:" + AiTasks.SONNET).stream().filter(i -> Boolean.TRUE.equals(i.data().get("simple"))).count();
        long simpleBoth = items(run, "분류:" + AiTasks.HAIKU).stream().filter(h -> {
            Item s = find(run, "분류:" + AiTasks.SONNET, h.id());
            return s != null && s.data() != null && Objects.equals(h.data().get("simple"), s.data().get("simple"));
        }).count();
        md.append(String.format("- 단순 문제 판정(Sonnet): %d문제, 두 모델 판정 일치 %d/%d%n", simple, simpleBoth, both));
        md.append(String.format("- 두 모델 일치: 소단원 %d/%d (%s), 유형 %d/%d (%s)%n- Sonnet이 새 유형을 만든 문제: %d%n",
                sameSub, both, pct(sameSub, both), sameType, both, pct(sameType, both), newTypes));
        md.append("- 선생님 판단 비교: `review-types.md`에 맞음/틀림 표시 후 집계\n");

        // 요약
        List<Item> sums = items(run, "해설 요약");
        long incl = sums.stream().filter(i -> "true".equals(i.data().get("answerIncluded"))).count();
        long withAnswer = sums.stream().filter(i -> !"정답 없음".equals(i.data().get("answerIncluded"))).count();
        long rubrics = sums.stream().filter(i -> !String.valueOf(i.data().get("rubric")).isBlank()).count();
        md.append(String.format("%n## 3. 해설 요약%n%n- %d문제 요약, 정답지 최종 답이 요약에 그대로 들어감 %d/%d (%s), AI 채점 기준 생성 %d%n",
                sums.size(), incl, withAnswer, pct((int) incl, (int) withAnswer), rubrics));
        long meta = sums.stream().filter(i -> Boolean.TRUE.equals(i.data().get("metaTalk"))).count();
        md.append(String.format("- 원문·정답지 이야기가 섞인 요약 %d (등록 때는 다시 만들고, 그래도 섞이면 확인 필요)%n", meta));

        // 정답 인용
        List<Item> quotes = items(run, "정답 인용");
        long valid = quotes.stream().filter(i -> Boolean.TRUE.equals(i.data().get("valid"))).count();
        int compared = 0;
        int right = 0;
        List<String> wrong = new ArrayList<>();
        Map<String, EvalProblem> byId = new LinkedHashMap<>();
        all.forEach(p -> byId.put(p.id(), p));
        for (Item i : quotes) {
            EvalProblem p = byId.get(i.id());
            String label = p == null ? null : labels.get(labelKey(p));
            if (label == null || !Boolean.TRUE.equals(i.data().get("valid"))) {
                continue;
            }
            compared++;
            AnswerCompare.Verdict v = AnswerCompare.compare(label, i.data().get("quote").toString());
            if (v.same()) {
                right++;
            } else {
                wrong.add(i.id() + ": 라벨 \"" + label + "\" / 인용 \"" + one(i.data().get("quote")) + "\"");
            }
        }
        md.append(String.format("%n## 4. 정답 찾기 보조(원문 인용)%n%n- 규칙으로 못 뽑은 %d문제 중 원문 인용 확인 %d (%s), 못 찾음·인용 아님 %d%n"
                        + "- 라벨과 비교 %d개 중 같음 %d (%s)%n", quotes.size(), valid, pct((int) valid, quotes.size()),
                quotes.size() - valid, compared, right, pct(right, compared)));
        wrong.forEach(w -> md.append("  - 다름: ").append(w).append('\n'));
        quotes.stream().filter(i -> !Boolean.TRUE.equals(i.data().get("valid"))).forEach(i ->
                md.append("  - ").append(i.data().get("note")).append(": ").append(i.id()).append('\n'));

        // 원본 풀이
        List<Item> orig = items(run, "원본 풀이");
        long origSame = orig.stream().filter(i -> Boolean.TRUE.equals(i.data().get("same"))).count();
        md.append(String.format("%n## 5. 원본 독립 풀이(정답지 답과 비교)%n%n- %d문제 중 같음 %d (%s). 다르면 풀이기 오류이거나 정답지에서 뽑은 답이 틀린 것%n",
                orig.size(), origSame, pct((int) origSame, orig.size())));
        orig.stream().filter(i -> !Boolean.TRUE.equals(i.data().get("same"))).forEach(i -> md.append("  - ").append(i.id())
                .append(": 정답지 \"").append(one(i.data().get("expected"))).append("\" / 풀이 \"").append(one(i.data().get("solved")))
                .append("\" — ").append(i.data().get("reason")).append('\n'));

        // 변형
        md.append("\n## 6. 변형 + 독립 풀이\n\n");
        int firstPass = 0;
        int laterPass = 0;
        int failed = 0;
        int ruleFails = 0;
        int solveCatches = 0;
        for (EvalProblem p : run.variants()) {
            int passAt = 0;
            int tries = 0;
            for (int a = 1; a <= 3; a++) {
                Item v = find(run, "변형", p.id() + "#" + a);
                if (v == null) {
                    break;
                }
                tries++;
                if (v.data() != null && !((List<?>) v.data().get("ruleProblems")).isEmpty()) {
                    ruleFails++;
                    continue;
                }
                Item s = find(run, "변형 풀이", p.id() + "#" + a);
                if (s != null && s.data() != null && Boolean.TRUE.equals(s.data().get("same"))) {
                    passAt = a;
                    break;
                }
                if (s != null && s.data() != null) {
                    solveCatches++;
                }
            }
            if (tries == 0) {
                continue;
            }
            if (passAt == 1) {
                firstPass++;
            } else if (passAt > 1) {
                laterPass++;
            } else {
                failed++;
            }
        }
        int tried = firstPass + laterPass + failed;
        md.append(String.format("- %d문제: 첫 시도 통과 %d, 다시 만들어 통과 %d, 3번 모두 실패(원본으로 되돌림) %d → 통과율 %s%n",
                tried, firstPass, laterPass, failed, pct(firstPass + laterPass, tried)));
        md.append(String.format("- 규칙 검사에서 떨어진 시도 %d, 독립 풀이와 답이 달라 떨어진 시도 %d(독립 풀이가 잡은 것)%n", ruleFails, solveCatches));
        md.append("- 통과한 변형의 정답이 정말 맞는지: `review-variants.md`(개발자 검산 → 선생님 10개 확인)\n");

        // 비용·시간
        md.append("\n## 7. 비용과 시간\n\n| 작업 | 건수 | 실패 | 비용 | 평균 시간 |\n| --- | --- | --- | --- | --- |\n");
        Map<String, List<Item>> byTask = new LinkedHashMap<>();
        run.items().forEach(i -> byTask.computeIfAbsent(i.task().replaceFirst(":claude-.*", ":" + modelShort(i.task())), k -> new ArrayList<>()).add(i));
        double total = 0;
        for (var e : byTask.entrySet()) {
            double cost = e.getValue().stream().mapToDouble(Item::cost).sum();
            total += cost;
            long fails = e.getValue().stream().filter(i -> i.error() != null).count();
            double avg = e.getValue().stream().filter(i -> !i.cached()).mapToLong(Item::millis).average().orElse(0) / 1000.0;
            md.append(String.format("| %s | %d | %d | $%.3f | %.1f초 |%n", e.getKey(), e.getValue().size(), fails, cost, avg));
        }
        md.append(String.format("| **합계** | %d | | **$%.3f** | |%n", run.items().size(), total));
        md.append("\n(저장본으로 다시 돌린 항목은 비용 0, 시간은 처음 호출 때 값)\n");
        List<Item> errors = run.items().stream().filter(i -> i.error() != null).toList();
        if (!errors.isEmpty()) {
            md.append("\n## 실패한 호출\n\n");
            errors.forEach(i -> md.append("- ").append(i.task()).append(" ").append(i.id()).append(": ").append(i.error()).append('\n'));
        }
        return md.toString();
    }

    public static String reviewTypes(Run run, List<EvalProblem> all) {
        Map<String, EvalProblem> byId = new LinkedHashMap<>();
        all.forEach(p -> byId.put(p.id(), p));
        StringBuilder md = new StringBuilder("# 유형 확인표(선생님용)\n\n");
        md.append("마지막 칸에 O(맞음) 또는 X(틀림)를 적어 주세요. 틀리면 맞는 유형을 짧게 적어 주셔도 됩니다.\n");
        md.append("\"단순\" 칸은 AI가 시험지에서 뺄 단순 문제(O/X·용어 빈칸 등)로 본 것입니다. 판정이 틀리면 같이 적어 주세요.\n\n");
        run.types().forEach((unit, ts) -> {
            md.append("**").append(unit).append(" 대표 유형**\n\n");
            for (Typed t : ts) {
                md.append("- ").append(t.subUnit()).append(" — ").append(t.name()).append(": ").append(t.description()).append('\n');
            }
            md.append('\n');
        });
        md.append("| # | 문제(첫머리) | 소단원 | 유형(AI) | 난이도(AI / 책) | 단순 | 맞음? |\n| --- | --- | --- | --- | --- | --- | --- |\n");
        int k = 1;
        for (Item i : items(run, "분류:" + AiTasks.SONNET)) {
            EvalProblem p = byId.get(i.id());
            md.append("| ").append(k++).append(" | ").append(cell(p == null ? i.id() : p.head())).append(" | ")
                    .append(i.data().get("subUnit")).append(" | ").append(i.data().get("type"))
                    .append(Boolean.TRUE.equals(i.data().get("newType")) ? " (새 유형)" : "").append(" | ")
                    .append(i.data().get("difficulty")).append(" / ").append("null".equals(i.data().get("book")) ? "-" : i.data().get("book"))
                    .append(" | ").append(Boolean.TRUE.equals(i.data().get("simple")) ? "단순" : "").append(" |  |\n");
        }
        return md.toString();
    }

    public static String reviewVariants(Run run) {
        StringBuilder md = new StringBuilder("# 변형 문제 검산표\n\n");
        md.append("독립 풀이를 통과한 변형만 싣는다. \"개발자 검산\"은 개발자가 직접 푼 결과, \"선생님\" 칸은 표시된 10개만 확인해 주세요.\n\n");
        int k = 1;
        for (EvalProblem p : run.variants()) {
            for (int a = 1; a <= 3; a++) {
                Item s = find(run, "변형 풀이", p.id() + "#" + a);
                Item v = find(run, "변형", p.id() + "#" + a);
                if (s == null || v == null || s.data() == null || !Boolean.TRUE.equals(s.data().get("same"))) {
                    continue;
                }
                md.append("## ").append(k).append(". ").append(p.id()).append(a > 1 ? " (" + a + "번째 시도)" : "")
                        .append(k <= 10 ? " — **선생님 확인**" : "").append("\n\n");
                md.append("- 원문: ").append(one(p.body())).append('\n');
                md.append("- 변형: ").append(one(v.data().get("body"))).append('\n');
                List<?> choices = (List<?>) v.data().get("choices");
                if (!choices.isEmpty()) {
                    md.append("- 보기: ");
                    for (int c = 0; c < choices.size(); c++) {
                        md.append("①②③④⑤".charAt(Math.min(c, 4))).append(' ').append(choices.get(c)).append("  ");
                    }
                    md.append("(정답 ").append(v.data().get("choiceAnswer")).append(")\n");
                }
                md.append("- AI 정답: ").append(v.data().get("answers")).append(" / 독립 풀이: ").append(s.data().get("solved")).append('\n');
                md.append("- 해설: ").append(one(v.data().get("explanation"))).append('\n');
                md.append("- 개발자 검산: \n- 선생님: \n\n");
                k++;
            }
        }
        return md.toString();
    }

    private static List<Item> items(Run run, String task) {
        return run.items().stream().filter(i -> i.task().equals(task) && i.data() != null).toList();
    }

    private static Item find(Run run, String task, String id) {
        return run.items().stream().filter(i -> i.task().equals(task) && i.id().equals(id)).findFirst().orElse(null);
    }

    private static String modelShort(String task) {
        return task.contains("haiku") ? "Haiku" : task.contains("sonnet") ? "Sonnet" : task.contains("opus") ? "Opus" : "";
    }

    private static String pct(int a, int b) {
        return b == 0 ? "-" : String.format("%.0f%%", 100.0 * a / b);
    }

    private static String one(Object o) {
        return String.valueOf(o).replace("\n", " ⏎ ");
    }

    private static String cell(String s) {
        return s.replace("|", "/").replace("\n", " ");
    }
}
