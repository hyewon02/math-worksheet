package com.mathworksheet.variant;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.mathworksheet.ai.CachedLlmClient;
import com.mathworksheet.ai.ClaudeLlmClient;
import com.mathworksheet.ai.LlmBudgetException;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;

/**
 * 변형 만들기 작업(시험지 만들기의 "변형 포함"·"유형 변형 연습지"). 원본마다 필요한 개수만큼 저장된 변형을 먼저 쓰고,
 * 모자라면 새로 만든다(설계서 5장 B 6). 새로 만드는 것은 여러 개를 동시에 돌리고 화면은 진행 상황을 물어 본다.
 * 작업마다 비용 상한을 둔다(넘으면 거기서 멈추고 만든 만큼만 돌려준다). 작업 상태는 메모리에만 둔다(결과 문제는 DB에 저장됨).
 */
@Component
public class VariantJobs {

    private static final Logger log = LoggerFactory.getLogger(VariantJobs.class);
    /** 변형 하나의 비용 상한 계산용(실측: 그림 없음 약 $0.03, 그림 있음 약 $0.08, 다시 만들기 포함 넉넉히) */
    static final double DOLLARS_PER_VARIANT = 0.15;
    private static final int KEEP_JOBS = 20;

    /** @param count 이 원본의 변형 몇 개 */
    public record Item(long problemId, int count) {
    }

    /** @param reused 저장된 변형을 다시 쓴 개수 */
    public record ItemResult(long problemId, List<Long> variantIds, int reused, List<String> failures) {
    }

    public record JobView(String id, String state, int total, int done, List<ItemResult> results, double dollars,
                          String stoppedBy) {
    }

    private final VariantService service;
    private final LlmClient llm;
    private final LlmCredentialsProvider credentials;
    private final AppPaths paths;
    private final AppProperties properties;
    private final Map<String, Job> jobs = new LinkedHashMap<>();

    private final com.mathworksheet.usage.MonthLimit monthLimit;

    public VariantJobs(VariantService service, LlmClient llm, LlmCredentialsProvider credentials, AppPaths paths,
                       AppProperties properties, com.mathworksheet.usage.MonthLimit monthLimit) {
        this.monthLimit = monthLimit;
        this.service = service;
        this.llm = llm;
        this.credentials = credentials;
        this.paths = paths;
        this.properties = properties;
    }

    /** @param exclude 지금 시험지에 이미 있는 문제(같은 변형을 두 번 쓰지 않게) */
    public synchronized String start(List<Item> items, Collection<Long> exclude) {
        if (items.isEmpty()) {
            throw ApiException.badRequest("변형할 문제를 골라 주세요.");
        }
        monthLimit.check();
        int total = items.stream().mapToInt(Item::count).sum();
        if (total < 1 || total > 100) {
            throw ApiException.badRequest("변형 문항 수는 1~100개로 정해 주세요.");
        }
        Job job = new Job(UUID.randomUUID().toString().substring(0, 8), items, total);
        jobs.put(job.id, job);
        while (jobs.size() > KEEP_JOBS) {
            jobs.remove(jobs.keySet().iterator().next());
        }
        Thread runner = new Thread(() -> run(job, Set.copyOf(exclude)), "variant-job-" + job.id);
        runner.setDaemon(true);
        runner.start();
        return job.id;
    }

    public synchronized JobView view(String id) {
        Job job = jobs.get(id);
        if (job == null) {
            throw ApiException.notFound("변형 작업을 찾을 수 없습니다(앱을 다시 켰으면 처음부터 해 주세요).");
        }
        return job.view();
    }

    private void run(Job job, Set<Long> exclude) {
        boolean ai = !llm.needsKey() || credentials.get().isPresent();
        // 비용 상한: 새로 만들 개수에 맞추되 설정값보다 작아지지 않게
        double cap = Math.max(properties.llm().maxDollarsPerVariantRun(), job.total * DOLLARS_PER_VARIANT);
        CachedLlmClient.Budget budget = new CachedLlmClient.Budget(job.total * 20, cap);
        AiTasks tasks = new AiTasks(new CachedLlmClient(llm, paths.root().resolve("ai-cache"), budget));
        Path work = paths.work().resolve("variants");
        ExecutorService pool = Executors.newFixedThreadPool(properties.llm().concurrency());
        try {
            List<Runnable> toMake = new ArrayList<>();
            for (Item item : job.items) {
                ItemState state = job.state(item.problemId());
                List<Long> stored = service.stored(item.problemId()).stream().filter(id -> !exclude.contains(id)).toList();
                int reuse = Math.min(stored.size(), item.count());
                state.reuse(stored.subList(0, reuse));
                job.done.addAndGet(reuse);
                // 같은 원본의 변형은 차례로 만든다(앞에서 만든 것을 알려 줘 겹치지 않게). 서로 다른 원본은 동시에
                int need = item.count() - reuse;
                if (need > 0) {
                    toMake.add(() -> makeAll(job, state, tasks, work, ai, need));
                }
            }
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            toMake.forEach(r -> futures.add(pool.submit(r)));
            for (var f : futures) {
                try {
                    f.get();
                } catch (Exception e) {
                    log.warn("변형 작업 {} 한 개 실패: {}", job.id, e.getMessage());
                }
            }
        } finally {
            pool.shutdownNow();
            job.dollars = budget.dollars();
            job.finished = true;
            log.info("변형 작업 {}: {}개 중 {}개, ${}", job.id, job.total, job.made(), String.format("%.3f", budget.dollars()));
        }
    }

    private void makeAll(Job job, ItemState state, AiTasks tasks, Path work, boolean ai, int need) {
        List<String> avoid = new ArrayList<>();
        boolean first = true;
        for (int k = 0; k < need; k++) {
            Long id = makeOne(job, state, tasks, work, ai, avoid, first);
            first = false;
            if (id == null && state.lastFailureFinal()) {
                // 그림 틀이 없는 것처럼 다시 해도 안 되는 이유면 남은 개수도 같은 이유로 뺀다
                for (int r = k + 1; r < need; r++) {
                    state.fail(state.lastFailure());
                    job.done.incrementAndGet();
                }
                return;
            }
        }
    }

    private Long makeOne(Job job, ItemState state, AiTasks tasks, Path work, boolean ai, List<String> avoid, boolean first) {
        try {
            if (!ai) {
                state.fail("AI 키가 없어 변형을 만들 수 없음(설정에서 키를 넣어 주세요)", true);
                return null;
            }
            if (job.stoppedBy != null) {
                state.fail("비용 상한에 닿아 만들지 않음", true);
                return null;
            }
            VariantService.Source source = state.source(service);
            if (first) {
                avoid.addAll(service.storedBodies(state.problemId));
            }
            VariantService.Generated g = service.generate(tasks, source, avoid);
            if (!g.ok()) {
                state.fail(g.failure(), g.variant() != null && g.variant().impossible());
                return null;
            }
            long id = service.save(state.problemId, g, work);
            avoid.add(g.variant().body());
            state.made(id);
            return id;
        } catch (LlmBudgetException e) {
            job.stoppedBy = e.getMessage();
            state.fail("비용 상한에 닿아 만들지 않음", true);
        } catch (ApiException e) {
            state.fail(e.getMessage(), true);
        } catch (RuntimeException e) {
            log.warn("변형 만들기 실패(원본 {})", state.problemId, e);
            state.fail("만들지 못함: " + e.getMessage(), false);
        } finally {
            job.done.incrementAndGet();
        }
        return null;
    }

    private static final class Job {
        final String id;
        final List<Item> items;
        final int total;
        final AtomicInteger done = new AtomicInteger();
        final Map<Long, ItemState> states = new LinkedHashMap<>();
        volatile boolean finished;
        volatile double dollars;
        volatile String stoppedBy;

        Job(String id, List<Item> items, int total) {
            this.id = id;
            this.items = List.copyOf(items);
            this.total = total;
            items.forEach(i -> states.computeIfAbsent(i.problemId(), ItemState::new));
        }

        ItemState state(long problemId) {
            return states.get(problemId);
        }

        int made() {
            return states.values().stream().mapToInt(s -> s.ids().size()).sum();
        }

        synchronized JobView view() {
            List<ItemResult> results = states.values().stream()
                    .map(s -> new ItemResult(s.problemId, s.ids(), s.reused, s.failures())).toList();
            return new JobView(id, finished ? "DONE" : "RUNNING", total, Math.min(done.get(), total), results, dollars, stoppedBy);
        }
    }

    private static final class ItemState {
        final long problemId;
        private final List<Long> ids = new ArrayList<>();
        private final List<String> failures = new ArrayList<>();
        int reused;
        private VariantService.Source source;

        ItemState(long problemId) {
            this.problemId = problemId;
        }

        synchronized void reuse(List<Long> stored) {
            ids.addAll(stored);
            reused = stored.size();
        }

        synchronized void made(long id) {
            ids.add(id);
        }

        private String lastFailure;
        private boolean lastFinal;

        synchronized void fail(String reason) {
            failures.add(reason);
        }

        /** @param fin 다시 해도 안 되는 이유(그림 틀 없음, 정답 없음, 키 없음, 비용 상한) */
        synchronized void fail(String reason, boolean fin) {
            failures.add(reason);
            lastFailure = reason;
            lastFinal = fin;
        }

        synchronized boolean lastFailureFinal() {
            return lastFinal;
        }

        synchronized String lastFailure() {
            return lastFailure;
        }

        /** 원본 읽기는 한 번만(같은 원본의 변형 여러 개가 같은 입력을 쓴다) */
        synchronized VariantService.Source source(VariantService service) {
            if (source == null) {
                source = service.load(problemId);
            }
            return source;
        }

        synchronized List<Long> ids() {
            return List.copyOf(ids);
        }

        synchronized List<String> failures() {
            return List.copyOf(failures);
        }
    }
}
