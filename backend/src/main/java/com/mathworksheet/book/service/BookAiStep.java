package com.mathworksheet.book.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.mathworksheet.ai.CachedLlmClient;
import com.mathworksheet.ai.LlmBudgetException;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.ai.task.StandardUnits;
import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.pdf.answer.AnswerMatcher;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;

/**
 * 책 등록의 AI 처리(설계서 5장 A-8·A-9, 14장 2단계 결정). LLM은 허용 용도로만 부른다(절대 원칙 2).
 * <ol>
 *   <li>단원 → 표준 중단원 연결(이름이 들어 있으면, 없으면 그 학년 전체를 후보로). 선생님이 단원 표에서 고친다</li>
 *   <li>표준 중단원에 유형 목록이 없으면 대표 유형 추천(Sonnet)</li>
 *   <li>문제마다: 분류(Haiku: 소단원·유형·단순 문제, 난이도는 책 표시가 없을 때만), 해설 요약(Haiku, 원문 이야기가 섞이면
 *       한 번 다시), 규칙으로 못 뽑은 정답은 원문 인용(Sonnet, 코드가 원문 포함 확인), 그림 없는 문제는 원본 독립 풀이(Sonnet)로
 *       정답지 답과 비교</li>
 * </ol>
 * 같은 요청은 저장본(데이터 폴더 ai-cache)을 쓰고, 책 한 권마다 비용·호출 수 상한을 둔다. 원본 본문·보기·정답지 정답은 바꾸지 않는다.
 */
@Component
public class BookAiStep {

    private static final Logger log = LoggerFactory.getLogger(BookAiStep.class);

    public record Outcome(boolean ran, int problems, int calls, double dollars, String stoppedBy) {
    }

    private final LlmClient llm;
    private final LlmCredentialsProvider credentials;
    private final StandardUnitRepository standardUnits;
    private final SolvingTypeRepository types;
    private final UnitRepository units;
    private final AppPaths paths;
    private final AppProperties properties;
    private final ImportProgress progress;

    public BookAiStep(LlmClient llm, LlmCredentialsProvider credentials, StandardUnitRepository standardUnits,
                      SolvingTypeRepository types, UnitRepository units, AppPaths paths, AppProperties properties,
                      ImportProgress progress) {
        this.llm = llm;
        this.credentials = credentials;
        this.standardUnits = standardUnits;
        this.types = types;
        this.units = units;
        this.paths = paths;
        this.properties = properties;
        this.progress = progress;
    }

    /** AI를 쓸 수 있는가(키가 있음). 테스트의 가짜 LLM은 항상 쓸 수 있다 */
    public boolean available() {
        return !(llm instanceof com.mathworksheet.ai.ClaudeLlmClient) || credentials.get().isPresent();
    }

    public Outcome process(Book book, List<BookAnalyzer.Analyzed> analyzed) {
        if (!available()) {
            analyzed.forEach(a -> a.problem().flag("AI 키가 없어 분류·요약을 하지 않음"));
            return new Outcome(false, 0, 0, 0, "AI 키 없음");
        }
        // 상한은 문제 수에 맞춘다(문제집처럼 문제가 많은 책도 중간에 멈추지 않게)
        CachedLlmClient.Budget budget = new CachedLlmClient.Budget(properties.llm().callsFor(analyzed.size()),
                properties.llm().dollarsFor(analyzed.size()));
        AiTasks ai = new AiTasks(new CachedLlmClient(llm, paths.root().resolve("ai-cache"), budget));
        String stopped = null;
        int done = 0;
        ExecutorService pool = Executors.newFixedThreadPool(properties.llm().concurrency());
        List<Future<Computed>> futures = new ArrayList<>();
        try {
            Map<Long, List<StandardUnit>> midsByUnit = linkStandardUnits(book);
            Map<Long, List<AiTasks.Typed>> typesByMid = new LinkedHashMap<>();
            for (List<StandardUnit> mids : midsByUnit.values()) {
                for (StandardUnit mid : mids) {
                    typesByMid.computeIfAbsent(mid.getId(), id -> ensureTypes(ai, mid, analyzed));
                }
            }
            // AI 호출은 여러 개를 동시에(외부 API 대기 시간이 대부분), DB 반영은 이 스레드에서 책 순서대로
            for (BookAnalyzer.Analyzed a : analyzed) {
                Prepared prepared = prepare(a, midsByUnit.getOrDefault(a.problem().getUnitId(), List.of()), typesByMid);
                futures.add(pool.submit(() -> compute(ai, prepared)));
            }
            for (int i = 0; i < analyzed.size(); i++) {
                progress.update(book.getId(), "AI가 분류·요약하는 중 " + (done + 1) + "/" + analyzed.size(), done, analyzed.size());
                Computed c = await(futures.get(i));
                apply(analyzed.get(i), c, midsByUnit.getOrDefault(analyzed.get(i).problem().getUnitId(), List.of()));
                done++;
            }
        } catch (LlmBudgetException e) {
            stopped = e.getMessage();
            futures.forEach(f -> f.cancel(true));
            for (int i = done; i < analyzed.size(); i++) {
                analyzed.get(i).problem().flag("AI 처리 안 함(비용 상한)");
            }
        } finally {
            pool.shutdownNow();
        }
        log.info("책 {} AI 처리: 문제 {}개, 새 호출 {}회, 저장본 {}회, ${}", book.getTitle(), done, budget.calls(),
                budget.cachedHits(), String.format("%.3f", budget.dollars()));
        return new Outcome(true, done, budget.calls(), budget.dollars(), stopped);
    }

    // ---------- 표준 단원·대표 유형 ----------

    /** 단원 → 표준 중단원. 이미 연결돼 있으면 그대로(선생님이 고친 값), 없으면 이름으로 찾는다 */
    Map<Long, List<StandardUnit>> linkStandardUnits(Book book) {
        List<StandardUnit> all = standardUnits.findByGradeOrderBySortOrderAsc(book.getGrade());
        List<StandardUnit> mids = all.stream().filter(s -> s.getLevel() == UnitLevel.MID).toList();
        Map<Long, List<StandardUnit>> out = new LinkedHashMap<>();
        for (Unit u : units.findByBookIdOrderBySortOrderAsc(book.getId())) {
            if (u.getStandardUnitIds().isEmpty()) {
                String name = u.getName().replaceAll("\\s", "");
                for (StandardUnit m : mids) {
                    String key = m.getName().replace("의 성질", "").replaceAll("\\s", "");
                    if (name.contains(key)) {
                        u.getStandardUnitIds().add(m.getId());
                    }
                }
            }
            List<StandardUnit> linked = mids.stream().filter(m -> u.getStandardUnitIds().contains(m.getId())).toList();
            out.put(u.getId(), linked.isEmpty() ? mids : linked);
        }
        return out;
    }

    /** 표준 중단원의 소단원들에 유형이 없으면 AI가 대표 유형을 추천한다(선생님이 책 상세에서 확인) */
    private List<AiTasks.Typed> ensureTypes(AiTasks ai, StandardUnit mid, List<BookAnalyzer.Analyzed> analyzed) {
        List<StandardUnit> subs = standardUnits.findByGradeOrderBySortOrderAsc(mid.getGrade()).stream()
                .filter(s -> mid.getId().equals(s.getParentId())).toList();
        List<SolvingType> existing = types.findByStandardUnitIdIn(subs.stream().map(StandardUnit::getId).toList());
        if (existing.isEmpty()) {
            List<String> heads = analyzed.stream().limit(40).map(a -> head(a.problem().getBodyMarkdown())).toList();
            AiTasks.UnitTypesResult r = ai.unitTypes(unit(mid, subs), heads);
            for (AiTasks.Typed t : r.types()) {
                subs.stream().filter(s -> s.getName().equals(t.subUnit())).findFirst().ifPresent(s -> {
                    if (types.findByStandardUnitIdAndName(s.getId(), t.name()).isEmpty()) {
                        types.save(new SolvingType(s.getId(), cut(t.name(), 100), cut(t.description(), 500), true, false));
                    }
                });
            }
            existing = types.findByStandardUnitIdIn(subs.stream().map(StandardUnit::getId).toList());
        }
        List<AiTasks.Typed> out = new ArrayList<>();
        for (SolvingType t : existing) {
            String sub = subs.stream().filter(s -> s.getId().equals(t.getStandardUnitId())).map(StandardUnit::getName).findFirst().orElse("");
            out.add(new AiTasks.Typed(sub, t.getName(), t.getDescription()));
        }
        return out;
    }

    // ---------- 문제 하나: 준비(DB, 이 스레드) → AI 호출(동시) → 반영(DB, 이 스레드) ----------

    /** AI 호출에 필요한 것을 미리 담는다(작업 스레드는 DB를 만지지 않는다) */
    record Prepared(AiTasks.ProblemInput input, StandardUnits.Unit unit, List<AiTasks.Typed> typed, boolean solvable,
                    boolean choice, boolean summarize) {
    }

    /** AI 결과. 실패하면 error */
    record Computed(AiTasks.Classified classified, AiTasks.Summary summary, AiTasks.Quote quote, AiTasks.Solved solved,
                    String error) {
    }

    private Prepared prepare(BookAnalyzer.Analyzed a, List<StandardUnit> mids, Map<Long, List<AiTasks.Typed>> typesByMid) {
        Problem p = a.problem();
        AnswerMatcher.Match m = a.match();
        String explanation = explanation(m);
        String rubric = m.explanation() == null ? null : m.explanation().rubric();
        if (rubric != null && !rubric.isBlank()) {
            p.setRubric(rubric);
        }
        int sub = a.extracted().markers().kind() == com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind.SUBQUESTIONS
                ? Math.max(1, a.extracted().markers().count()) : 1;
        AiTasks.ProblemInput input = new AiTasks.ProblemInput(String.valueOf(p.getId()), p.textWithChoices(), p.getAnswer(),
                explanation, p.isEssay(), p.getType() == ProblemType.CHOICE, sub, rubric);
        StandardUnits.Unit unit = null;
        List<AiTasks.Typed> typed = new ArrayList<>();
        if (!mids.isEmpty()) {
            List<StandardUnit> subs = subsOf(mids);
            for (StandardUnit mid : mids) {
                typed.addAll(typesByMid.getOrDefault(mid.getId(), List.of()));
            }
            unit = new StandardUnits.Unit(mids.getFirst().getGrade(), mids.getFirst().getSemester() == null ? 0
                    : mids.getFirst().getSemester(), String.join(" / ", mids.stream().map(StandardUnit::getName).toList()),
                    subs.stream().map(StandardUnit::getName).toList());
        }
        // 그림이 있는 문제는 글만으로 풀 수 없어 독립 풀이를 하지 않는다
        boolean solvable = !a.hasFigure() && !p.getBodyMarkdown().contains("그림");
        return new Prepared(input, unit, typed, solvable, p.getType() == ProblemType.CHOICE, needsSummary(m, p.isEssay()));
    }

    /**
     * 정답지에 풀이가 없이 짧은 답만 있으면 요약할 것이 없다(답만 되풀이하는 "요약"이 된다, 비교 1차에서 발견). 서술형은 채점 기준을 함께 받으므로 부른다.
     */
    static boolean needsSummary(AnswerMatcher.Match m, boolean essay) {
        return essay || m.explanation() != null && m.explanation().text() != null && !m.explanation().text().isBlank();
    }

    /** 작업 스레드: AI만 부른다. 비용 상한은 그대로 던져 전체를 멈춘다 */
    static Computed compute(AiTasks ai, Prepared w) {
        AiTasks.ProblemInput input = w.input();
        boolean hasExplanation = input.explanation() != null && !input.explanation().isBlank();
        AiTasks.Classified c = null;
        AiTasks.Summary s = null;
        AiTasks.Quote q = null;
        AiTasks.Solved solved = null;
        try {
            if (w.unit() != null) {
                c = ai.classify(input, w.unit(), w.typed(), AiTasks.HAIKU);
            }
            if (hasExplanation && w.summarize()) {
                s = ai.summarize(input);
                if (s.metaTalk()) {
                    s = ai.summarize(input, 2);
                }
            }
            if (input.answer() == null && hasExplanation) {
                q = ai.quoteAnswer(input);
            }
            boolean answered = input.answer() != null || (q != null && q.valid());
            if (answered && w.solvable()) {
                solved = ai.solve(input.body(), List.of(), input.subQuestions());
            }
            return new Computed(c, s, q, solved, null);
        } catch (LlmBudgetException e) {
            throw e;
        } catch (LlmException e) {
            return new Computed(c, s, q, solved, e.getMessage());
        }
    }

    private static Computed await(Future<Computed> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI 처리가 중단되었습니다", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof LlmBudgetException b) {
                throw b;
            }
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    /** 이 스레드: 결과를 문제에 반영(유형 저장 등 DB) */
    private void apply(BookAnalyzer.Analyzed a, Computed c, List<StandardUnit> mids) {
        Problem p = a.problem();
        if (c.classified() != null) {
            applyClassification(p, c.classified(), subsOf(mids));
        }
        if (c.summary() != null) {
            applySummary(p, c.summary());
        }
        if (c.quote() != null) {
            if (c.quote().valid()) {
                BookAnalyzer.setAnswer(p, c.quote().quote());
                p.appendAiLog(log("ANSWER_QUOTE", "원문 인용: " + cut(c.quote().quote(), 60)));
            } else {
                p.flag("정답을 찾지 못함(해설에서 확인)");
            }
        }
        if (c.solved() != null && p.getAnswer() != null) {
            applySolved(p, c.solved());
        }
        if (c.error() != null) {
            p.flag("AI 처리 실패: " + cut(c.error(), 80));
        }
    }

    private List<StandardUnit> subsOf(List<StandardUnit> mids) {
        List<StandardUnit> subs = new ArrayList<>();
        for (StandardUnit mid : mids) {
            subs.addAll(standardUnits.findByGradeOrderBySortOrderAsc(mid.getGrade()).stream()
                    .filter(s -> mid.getId().equals(s.getParentId())).toList());
        }
        return subs;
    }

    private void applyClassification(Problem p, AiTasks.Classified c, List<StandardUnit> subs) {
        StandardUnit small = subs.stream().filter(s -> s.getName().equals(c.subUnit())).findFirst().orElse(null);
        Long typeId = null;
        if (small != null) {
            String name = cut(c.type(), 100);
            // AI가 목록의 이름을 조금 바꿔 쓰면(예: "다각형의 내각의 크기의 합, 정다각형의 한 내각") 새 유형을 만들지 않고 가까운 기존 유형으로
            SolvingType t = types.findByStandardUnitIdAndName(small.getId(), name)
                    .or(() -> closest(types.findByStandardUnitIdIn(List.of(small.getId())), name))
                    .orElseGet(() -> types.save(new SolvingType(small.getId(), name, null, false, false)));
            typeId = t.getId();
        }
        p.classify(small == null ? null : small.getId(), typeId);
        if (p.getDifficulty() == null) {
            p.setDifficulty(c.difficulty(), "AI");
        }
        if (c.simple() && !p.isSimple()) {
            p.markSimple(true, "AI");
        }
        p.appendAiLog(log("CLASSIFY", c.subUnit() + " / " + c.type() + " / " + c.difficulty() + (c.simple() ? " / 단순" : "")));
    }

    private void applySummary(Problem p, AiTasks.Summary s) {
        p.setExplanationSummary(s.summary());
        if (p.isEssay() && (p.getRubric() == null || p.getRubric().isBlank()) && !s.rubric().isBlank()) {
            // 정답지에 채점 기준이 없을 때만 AI가 쓴 기준(원본과 구분: AI 기록에 남김)
            p.setRubric(s.rubric());
            p.appendAiLog(log("SUMMARY", "채점 기준은 AI가 씀"));
        }
        if (s.metaTalk()) {
            p.flag("해설 요약에 원문 이야기가 섞임(요약 확인)");
        }
    }

    /** 그림 없는 문제: 정답을 보여 주지 않고 풀게 해서 정답지 답과 다르면 확인 필요(10-29 사용자 승인) */
    private void applySolved(Problem p, AiTasks.Solved s) {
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

    /** 이만큼 비슷하면 같은 유형으로 본다(글자 두 개씩 묶음의 겹침 비율) */
    static final double SAME_TYPE = 0.6;

    /** 같은 소단원 유형 중 이름이 가장 비슷한 것. 한쪽 이름이 다른 쪽을 품거나 비슷함이 기준 이상일 때만 */
    static java.util.Optional<SolvingType> closest(List<SolvingType> candidates, String name) {
        String key = normalized(name);
        SolvingType best = null;
        double bestScore = 0;
        for (SolvingType t : candidates) {
            String other = normalized(t.getName());
            // 한쪽이 다른 쪽을 품으면 같은 유형(짧은 이름 하나가 모든 이름에 들어가지 않게 6글자 이상일 때만)
            boolean contains = Math.min(key.length(), other.length()) >= 6 && (key.contains(other) || other.contains(key));
            double score = contains ? 1.0 : similarity(key, other);
            if (score > bestScore) {
                bestScore = score;
                best = t;
            }
        }
        return bestScore >= SAME_TYPE ? java.util.Optional.ofNullable(best) : java.util.Optional.empty();
    }

    private static String normalized(String s) {
        return s.replaceAll("[\\s·,()\\[\\]]", "");
    }

    /** 글자 두 개씩 묶음(bigram)의 겹침: 2|A∩B|/(|A|+|B|) */
    static double similarity(String a, String b) {
        java.util.List<String> x = bigrams(a);
        java.util.List<String> y = new ArrayList<>(bigrams(b));
        if (x.isEmpty() || y.isEmpty()) {
            return a.equals(b) ? 1 : 0;
        }
        int common = 0;
        for (String g : x) {
            if (y.remove(g)) {
                common++;
            }
        }
        return 2.0 * common / (x.size() + bigrams(b).size());
    }

    private static java.util.List<String> bigrams(String s) {
        java.util.List<String> out = new ArrayList<>();
        for (int i = 0; i + 1 < s.length(); i++) {
            out.add(s.substring(i, i + 2));
        }
        return out;
    }

    // ---------- 공용 ----------

    static String explanation(AnswerMatcher.Match m) {
        String quick = m.quick() == null || m.quick().text() == null ? "" : m.quick().text();
        String exp = m.explanation() == null || m.explanation().text() == null ? "" : m.explanation().text();
        return (quick + "\n" + exp).strip();
    }

    private static StandardUnits.Unit unit(StandardUnit mid, List<StandardUnit> subs) {
        return new StandardUnits.Unit(mid.getGrade(), mid.getSemester() == null ? 0 : mid.getSemester(), mid.getName(),
                subs.stream().map(StandardUnit::getName).toList());
    }

    private static String log(String purpose, String text) {
        return LocalDateTime.now().withNano(0) + " " + purpose + " " + text;
    }

    private static String head(String body) {
        String one = body.replaceAll("\\s+", " ").strip();
        return one.length() > 70 ? one.substring(0, 70) + "…" : one;
    }

    private static String cut(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }

    /** 테스트용 */
    static Set<String> names(List<SolvingType> list) {
        Set<String> out = new LinkedHashSet<>();
        list.forEach(t -> out.add(t.getName()));
        return out;
    }
}
