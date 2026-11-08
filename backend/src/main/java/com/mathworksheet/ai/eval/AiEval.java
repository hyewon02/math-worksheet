package com.mathworksheet.ai.eval;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmBudgetException;
import com.mathworksheet.ai.LlmClient.Response;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.ai.task.AiTasks.Classified;
import com.mathworksheet.ai.task.AiTasks.Quote;
import com.mathworksheet.ai.task.AiTasks.Solved;
import com.mathworksheet.ai.task.AiTasks.Summary;
import com.mathworksheet.ai.task.AiTasks.Typed;
import com.mathworksheet.ai.task.AiTasks.Variant;
import com.mathworksheet.ai.task.StandardUnits;

/**
 * 2단계 AI 품질 측정(설계서 11장 2). 1단계 결과(split.json, answers.json)에서 문제 세트를 고르고
 * 대표 유형 → 분류(두 모델) → 해설 요약 → 정답 인용 → 원본 독립 풀이 → 변형 + 독립 풀이 순서로 실행한다.
 * 세트 고르기는 문제 id의 해시 순서라 실행마다 같다.
 */
public final class AiEval {

    /** @param units 이 결과 폴더의 문제가 속하는 표준 중단원 이름들 */
    public record SetSpec(String name, Path dir, List<String> units) {
    }

    public record Options(int classifyCount, int variantCount, int limit) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private AiEval() {
    }

    // ---------- 문제 읽기 ----------

    public static List<EvalProblem> load(SetSpec set) {
        try {
            JsonNode answers = JSON.readTree(set.dir().resolve("answers.json").toFile());
            List<EvalProblem> out = new ArrayList<>();
            for (JsonNode m : answers.path("matches")) {
                JsonNode p = m.path("problem");
                JsonNode quick = m.path("quick");
                JsonNode exp = m.path("explanation");
                String explanation = String.join("\n", text(quick, "text"), text(exp, "text")).strip();
                String rubric = exp.path("rubric").isTextual() ? exp.path("rubric").asText() : null;
                String mark = p.path("difficulty").isTextual() ? p.path("difficulty").asText() : null;
                String kind = p.path("markers").path("kind").asText();
                int sub = "SUBQUESTIONS".equals(kind) ? Math.max(1, p.path("markers").path("count").asInt()) : 1;
                String label = p.path("label").asText();
                String id = set.name() + ":" + p.path("page").asInt() + ":" + p.path("section").asText() + ":" + label;
                JsonNode fa = m.path("finalAnswer").path("answer");
                out.add(new EvalProblem(set.name(), id, p.path("page").asInt(), p.path("section").asText(), p.path("number").asInt(),
                        label, p.path("body").asText(), mark, EvalProblem.level(mark, p.path("section").asText()),
                        p.path("essay").asBoolean(), "CHOICES".equals(kind), sub, p.path("figures").size() > 0,
                        fa.isTextual() ? fa.asText() : null, explanation, rubric));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(JsonNode n, String field) {
        return n.path(field).isTextual() ? n.path(field).asText() : "";
    }

    /** 실행마다 같은 "무작위" 순서 */
    static List<EvalProblem> shuffled(List<EvalProblem> ps) {
        return ps.stream().sorted(Comparator.comparing(p -> hash(p.id()))).toList();
    }

    static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 분류 세트: 폴더별 몫은 문제 수에 비례, 그 안에서 책 난이도 표시가 있는 문제를 2/3 */
    static List<EvalProblem> classifySet(Map<String, List<EvalProblem>> bySet, int total) {
        List<EvalProblem> out = new ArrayList<>();
        int size = bySet.values().stream().mapToInt(List::size).sum();
        for (var e : bySet.entrySet()) {
            int n = Math.round((float) e.getValue().size() * total / size);
            List<EvalProblem> usable = shuffled(e.getValue()).stream().filter(p -> !p.explanation().isBlank()).toList();
            List<EvalProblem> marked = usable.stream().filter(p -> p.bookLevel() != null).toList();
            List<EvalProblem> plain = usable.stream().filter(p -> p.bookLevel() == null).toList();
            LinkedHashSet<EvalProblem> pick = new LinkedHashSet<>(marked.subList(0, Math.min(marked.size(), Math.round(n * 2f / 3))));
            for (EvalProblem p : plain) {
                if (pick.size() >= n) {
                    break;
                }
                pick.add(p);
            }
            for (EvalProblem p : marked) {
                if (pick.size() >= n) {
                    break;
                }
                pick.add(p);
            }
            out.addAll(pick);
        }
        return out;
    }

    /** 변형 세트: 그림 없는 문제(그림 틀은 5단계), 최종 답이 있는 문제, 폴더를 돌아가며 */
    static List<EvalProblem> variantSet(Map<String, List<EvalProblem>> bySet, Map<String, String> answers, int total) {
        List<List<EvalProblem>> queues = new ArrayList<>();
        for (List<EvalProblem> ps : bySet.values()) {
            queues.add(new ArrayList<>(shuffled(ps).stream()
                    .filter(p -> !p.hasFigure() && !p.body().contains("그림") && checkable(answers.get(p.id()), p.body())).toList()));
        }
        List<EvalProblem> out = new ArrayList<>();
        while (out.size() < total && queues.stream().anyMatch(q -> !q.isEmpty())) {
            for (List<EvalProblem> q : queues) {
                if (!q.isEmpty() && out.size() < total) {
                    out.add(q.removeFirst());
                }
            }
        }
        return out;
    }

    /**
     * 값으로 검산할 수 있는 문제인가: 답이 짧은 값이고(설명·예시·작도 순서가 아님), 본문이 작도·설명을 시키지 않는다.
     * 본문에 "그림"이 있으면 그림 표시가 빠졌어도 그림이 있는 문제로 본다(AI는 그림을 볼 수 없다).
     */
    static boolean checkable(String answer, String body) {
        if (answer == null || answer.isBlank() || answer.contains("예시") || answer.contains("풀이")) {
            return false;
        }
        String bare = answer.replaceAll("\\\\[a-zA-Z]+|[\\\\{}()\\s]", "");
        return bare.length() <= 40 && !body.matches("(?s).*(작도|설명하시오|설명하여라|이유를 쓰시오).*");
    }

    // ---------- 실행 ----------

    /** 한 항목의 결과(성공이면 data, 실패면 error) */
    public record Item(String task, String id, Map<String, Object> data, String error, double cost, long millis, boolean cached) {
    }

    public record Run(List<Item> items, List<EvalProblem> classified, List<EvalProblem> variants,
                      Map<String, List<Typed>> types, Map<String, String> answers, String stoppedBy) {
    }

    public static Run run(List<SetSpec> sets, AiTasks ai, Options o) {
        List<StandardUnits.Unit> all = StandardUnits.load();
        Map<String, List<EvalProblem>> bySet = new LinkedHashMap<>();
        Map<String, StandardUnits.Unit> unitOf = new LinkedHashMap<>();
        for (SetSpec s : sets) {
            bySet.put(s.name(), load(s));
            unitOf.put(s.name(), merged(s.units().stream().map(n -> StandardUnits.byName(all, n)).toList()));
        }
        List<Item> items = new ArrayList<>();
        Map<String, String> answers = new LinkedHashMap<>();
        bySet.values().forEach(ps -> ps.forEach(p -> answers.put(p.id(), p.ruleAnswer())));
        Map<String, List<Typed>> types = new LinkedHashMap<>();
        List<EvalProblem> cls = cap(classifySet(bySet, o.classifyCount()), o.limit());
        String stopped = null;
        try {
            // 1. 대표 유형(표준 중단원마다 한 번, 모든 폴더 문제 첫머리)
            for (String unitName : sets.stream().flatMap(s -> s.units().stream()).distinct().toList()) {
                StandardUnits.Unit unit = StandardUnits.byName(all, unitName);
                List<String> heads = sets.stream().filter(s -> s.units().contains(unitName))
                        .flatMap(s -> shuffled(bySet.get(s.name())).stream()).limit(40).map(EvalProblem::head).toList();
                List<Typed> ts = step(items, "대표 유형", unitName, () -> {
                    AiTasks.UnitTypesResult r = ai.unitTypes(unit, heads);
                    return new Out<>(r.types(), r.response(), Map.of("types", r.types()));
                });
                types.put(unitName, ts == null ? List.of() : ts);
            }
            // 2. 분류: Haiku와 Sonnet
            for (EvalProblem p : cls) {
                StandardUnits.Unit unit = unitOf.get(p.set());
                List<Typed> t = typesFor(types, sets, p.set());
                for (String model : List.of(AiTasks.HAIKU, AiTasks.SONNET)) {
                    step(items, "분류:" + model, p.id(), () -> {
                        Classified c = ai.classify(p.input(p.ruleAnswer()), unit, t, model);
                        return new Out<>(c, c.response(), Map.of("subUnit", c.subUnit(), "type", c.type(), "newType", c.newType(),
                                "difficulty", c.difficulty(), "simple", c.simple(), "book", String.valueOf(p.bookLevel()), "reason", c.reason()));
                    });
                }
            }
            // 3. 해설 요약
            for (EvalProblem p : cls) {
                step(items, "해설 요약", p.id(), () -> {
                    Summary s = ai.summarize(p.input(p.ruleAnswer()));
                    Map<String, Object> d = new LinkedHashMap<>();
                    d.put("summary", s.summary());
                    d.put("rubric", s.rubric());
                    d.put("metaTalk", s.metaTalk());
                    d.put("answerIncluded", p.ruleAnswer() == null ? "정답 없음" : String.valueOf(contains(s.summary(), p.ruleAnswer())));
                    return new Out<>(s, s.response(), d);
                });
            }
            // 4. 정답 인용: 규칙으로 못 뽑은 문제 전부
            List<EvalProblem> noAnswer = cap(bySet.values().stream().flatMap(List::stream)
                    .filter(p -> p.ruleAnswer() == null && !p.explanation().isBlank()).toList(), o.limit());
            for (EvalProblem p : noAnswer) {
                Quote q = step(items, "정답 인용", p.id(), () -> {
                    Quote r = ai.quoteAnswer(p.input(null));
                    Map<String, Object> d = new LinkedHashMap<>();
                    d.put("quote", String.valueOf(r.quote()));
                    d.put("valid", r.valid());
                    d.put("note", r.note());
                    return new Out<>(r, r.response(), d);
                });
                if (q != null && q.valid()) {
                    answers.put(p.id(), q.quote());
                }
            }
            // 5. 원본 독립 풀이(정답지 답과 비교 → 풀이기의 헛경보 비율)
            List<EvalProblem> var = cap(variantSet(bySet, answers, o.variantCount()), o.limit());
            for (EvalProblem p : var) {
                step(items, "원본 풀이", p.id(), () -> {
                    Solved s = ai.solve(p.body(), List.of(), p.subQuestions());
                    String expected = answers.get(p.id());
                    AnswerCompare.Verdict v = p.choice() ? choiceVerdict(expected, s) : AnswerCompare.compare(expected, s.joinedAnswer());
                    return new Out<>(s, s.response(), Map.of("expected", expected, "solved", s.joinedAnswer(),
                            "choice", s.choiceAnswer(), "same", v.same(), "reason", v.reason()));
                });
            }
            // 6. 변형 + 독립 풀이(최대 3번 시도)
            for (EvalProblem p : var) {
                String type = typeOf(items, p);
                String feedback = "";
                for (int attempt = 1; attempt <= 3; attempt++) {
                    int a = attempt;
                    String fb = feedback;
                    Variant v = step(items, "변형", p.id() + "#" + a, () -> {
                        Variant r = ai.variant(p.input(answers.get(p.id())), type, a, fb);
                        return new Out<>(r, r.response(), variantData(r, p));
                    });
                    if (v == null) {
                        break;
                    }
                    if (!v.problems().isEmpty()) {
                        feedback = "규칙 검사: " + String.join(", ", v.problems());
                        continue;
                    }
                    Solved s = step(items, "변형 풀이", p.id() + "#" + a, () -> {
                        Solved r = ai.solve(v.body(), v.choices(), p.subQuestions());
                        AnswerCompare.Verdict c = check(v, r, p.choice());
                        return new Out<>(r, r.response(), Map.of("solved", r.joinedAnswer(), "choice", r.choiceAnswer(),
                                "same", c.same(), "reason", c.reason(), "work", r.work()));
                    });
                    if (s == null) {
                        break;
                    }
                    AnswerCompare.Verdict c = check(v, s, p.choice());
                    if (c.same()) {
                        break;
                    }
                    feedback = "독립 풀이와 답이 다름(" + c.reason() + ")";
                }
            }
        } catch (LlmBudgetException e) {
            stopped = e.getMessage();
        }
        return new Run(items, cls, cap(variantSet(bySet, answers, o.variantCount()), o.limit()), types, answers, stopped);
    }

    static AnswerCompare.Verdict check(Variant v, Solved s, boolean choice) {
        if (choice) {
            if (s.choiceAnswer() != v.choiceAnswer()) {
                return new AnswerCompare.Verdict(false, "보기 번호가 다름(" + v.choiceAnswer() + " / " + s.choiceAnswer() + ")");
            }
            // 답 칸에 보기 번호만 썼으면(④) 번호가 같은 것으로 본다
            String only = v.joinedAnswer().strip();
            if (only.length() == 1 && "①②③④⑤".indexOf(only.charAt(0)) + 1 == v.choiceAnswer()) {
                return new AnswerCompare.Verdict(true, "같음(보기 번호)");
            }
            String chosen = v.choiceAnswer() >= 1 && v.choiceAnswer() <= v.choices().size() ? v.choices().get(v.choiceAnswer() - 1) : "";
            AnswerCompare.Verdict value = AnswerCompare.compare(v.joinedAnswer(), chosen);
            return value.same() ? value : new AnswerCompare.Verdict(false, "정답 보기의 값이 답과 다름(" + value.reason() + ")");
        }
        return AnswerCompare.compare(v.joinedAnswer(), s.joinedAnswer());
    }

    /** 객관식 원본: 정답지 보기 번호(①, ② 여럿일 수 있음)와 풀이가 고른 번호를 비교한다 */
    static AnswerCompare.Verdict choiceVerdict(String expected, Solved s) {
        java.util.Set<Integer> want = choiceNumbers(expected == null ? "" : expected);
        java.util.Set<Integer> got = s.choiceAnswer() > 0 && want.size() <= 1 ? java.util.Set.of(s.choiceAnswer())
                : choiceNumbers(s.joinedAnswer());
        return !want.isEmpty() && want.equals(got) ? new AnswerCompare.Verdict(true, "같음")
                : new AnswerCompare.Verdict(false, "보기 번호가 다름(" + expected + " / " + (got.isEmpty() ? s.choiceAnswer() : got) + ")");
    }

    /** "①, ②", "(1), (2)", "④"에서 보기 번호들 */
    static java.util.Set<Integer> choiceNumbers(String s) {
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([①-⑤])|[(（]\\s*([1-5])\\s*[)）]").matcher(s);
        while (m.find()) {
            out.add(m.group(1) != null ? m.group(1).charAt(0) - '①' + 1 : Integer.parseInt(m.group(2)));
        }
        return out;
    }

    private static Map<String, Object> variantData(Variant r, EvalProblem p) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("original", p.body());
        d.put("body", r.body());
        d.put("choices", r.choices());
        d.put("answers", r.answers());
        d.put("choiceAnswer", r.choiceAnswer());
        d.put("explanation", r.explanation());
        d.put("rubric", r.rubric());
        d.put("changes", r.changes());
        d.put("ruleProblems", r.problems());
        return d;
    }

    private static String typeOf(List<Item> items, EvalProblem p) {
        return items.stream().filter(i -> i.task().equals("분류:" + AiTasks.SONNET) && i.id().equals(p.id()) && i.data() != null)
                .map(i -> String.valueOf(i.data().get("type"))).findFirst().orElse("원문과 같은 유형");
    }

    private static List<Typed> typesFor(Map<String, List<Typed>> types, List<SetSpec> sets, String set) {
        List<Typed> out = new ArrayList<>();
        sets.stream().filter(s -> s.name().equals(set)).flatMap(s -> s.units().stream())
                .forEach(u -> out.addAll(types.getOrDefault(u, List.of())));
        return out;
    }

    /** 결과 폴더 하나가 중단원 여럿(출판사 B Ⅴ)이면 소단원을 합친 단원 하나로 */
    static StandardUnits.Unit merged(List<StandardUnits.Unit> units) {
        if (units.size() == 1) {
            return units.getFirst();
        }
        return new StandardUnits.Unit(units.getFirst().grade(), units.getFirst().semester(),
                String.join(" / ", units.stream().map(StandardUnits.Unit::name).toList()),
                units.stream().flatMap(u -> u.subs().stream()).toList());
    }

    static boolean contains(String text, String answer) {
        String t = squash(text);
        return AnswerCompare.parts(answer).stream().allMatch(part -> t.contains(squash(part)));
    }

    private static String squash(String s) {
        return s.replaceAll("\\\\[()\\[\\]]|\\\\mathrm|\\\\left|\\\\right|[\\s{}~]", "").replace("^\\circ", "°");
    }

    private static <T> List<T> cap(List<T> list, int limit) {
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    private record Out<T>(T value, Response response, Map<String, Object> data) {
    }

    /** 한 항목 실행. 일반 실패는 기록하고 이어 가고, 상한은 실행을 멈춘다 */
    private static <T> T step(List<Item> items, String task, String id, Supplier<Out<T>> body) {
        long start = System.currentTimeMillis();
        try {
            Out<T> o = body.get();
            items.add(new Item(task, id, o.data(), null, o.response().cost(), o.response().millis(), o.response().cached()));
            System.out.printf("  %s %s %s%n", task, id, o.response().cached() ? "(저장본)" : String.format("$%.4f", o.response().cost()));
            return o.value();
        } catch (LlmBudgetException e) {
            throw e;
        } catch (LlmException | IllegalArgumentException e) {
            items.add(new Item(task, id, null, e.getMessage(), 0, System.currentTimeMillis() - start, false));
            System.out.printf("  %s %s 실패: %s%n", task, id, e.getMessage());
            return null;
        }
    }

    // ---------- 파일 쓰기 ----------

    public static void write(Path file, Object value) {
        try {
            Files.createDirectories(file.getParent());
            JSON.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
