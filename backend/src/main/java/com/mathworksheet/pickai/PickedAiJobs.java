package com.mathworksheet.pickai;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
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
 * 뽑힌 문제 AI 작업의 진행(설계서 5장 B). 시험지 미리보기에 문제가 들어오면 화면이 시작하고 진행 상황을 물어 본다.
 * 할 일이 남은 문제만 여러 개를 동시에 처리하고, 작업마다 비용 상한을 둔다. 키가 없거나 상한에 닿아도 시험지 만들기는 막지 않는다
 * (해설은 정답지 풀이 앞부분을 쓴다). 작업 상태는 메모리에만 둔다(결과는 문제에 저장됨).
 */
@Component
public class PickedAiJobs {

    private static final Logger log = LoggerFactory.getLogger(PickedAiJobs.class);
    /** 문제 하나의 비용 상한 계산용(11-07 실측: 요약 $0.0004, 그림 포함 풀이 $0.006, 본문 대조 Sonnet $0.004, 넉넉히) */
    static final double DOLLARS_PER_PROBLEM = 0.05;
    private static final int KEEP_JOBS = 20;
    private static final int MAX_PROBLEMS = 200;

    /** @param state RUNNING, DONE, NO_KEY(키가 없어 하지 않음) */
    public record JobView(String id, String state, int total, int done, double dollars, String stoppedBy,
                          List<Long> problemIds, List<Long> flagged) {
    }

    private final PickedAiService service;
    private final LlmClient llm;
    private final LlmCredentialsProvider credentials;
    private final AppPaths paths;
    private final AppProperties properties;
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    /** 지금 다른 작업이 처리 중인 문제(같은 문제를 두 번 부르지 않게) */
    private final Set<Long> running = new HashSet<>();

    private final com.mathworksheet.usage.MonthLimit monthLimit;

    public PickedAiJobs(PickedAiService service, LlmClient llm, LlmCredentialsProvider credentials, AppPaths paths,
                        AppProperties properties, com.mathworksheet.usage.MonthLimit monthLimit) {
        this.monthLimit = monthLimit;
        this.service = service;
        this.llm = llm;
        this.credentials = credentials;
        this.paths = paths;
        this.properties = properties;
    }

    /** 본문 대조 모델. 설정이 없으면 Sonnet(11-07 시험: 알려진 오류 3/3, Haiku는 합쳐짐을 놓침. 사용자 결정) */
    String checkModel() {
        String m = properties.llm().bodyCheckModel();
        return m == null || m.isBlank() ? AiTasks.SONNET : m;
    }

    /** 할 일이 남은 문제만 맡는다. 남은 것이 없으면 바로 끝난 작업을 돌려준다 */
    public synchronized JobView start(Collection<Long> problemIds) {
        if (problemIds.size() > MAX_PROBLEMS) {
            throw ApiException.badRequest("한 번에 " + MAX_PROBLEMS + "문제까지 확인할 수 있습니다.");
        }
        List<Long> todo = service.pending(problemIds).stream().filter(id -> !running.contains(id)).toList();
        boolean ai = !llm.needsKey() || credentials.get().isPresent();
        Job job = new Job(UUID.randomUUID().toString().substring(0, 8), todo);
        jobs.put(job.id, job);
        while (jobs.size() > KEEP_JOBS) {
            jobs.remove(jobs.keySet().iterator().next());
        }
        if (!ai && !todo.isEmpty()) {
            job.noKey = true;
            job.finished = true;
            return job.view();
        }
        String limit = todo.isEmpty() ? null : monthLimit.reached();
        if (limit != null) {
            // 월 한도(6-3): AI 확인을 시작하지 않는다. 답지 해설은 정답지 풀이 앞부분을 쓴다
            job.limit = limit;
            job.finished = true;
            return job.view();
        }
        if (todo.isEmpty()) {
            job.finished = true;
            return job.view();
        }
        running.addAll(todo);
        Thread runner = new Thread(() -> run(job), "pick-ai-" + job.id);
        runner.setDaemon(true);
        runner.start();
        return job.view();
    }

    public synchronized JobView view(String id) {
        Job job = jobs.get(id);
        if (job == null) {
            throw ApiException.notFound("AI 확인 작업을 찾을 수 없습니다(앱을 다시 켰으면 미리보기를 다시 열어 주세요).");
        }
        return job.view();
    }

    private void run(Job job) {
        double cap = Math.max(properties.llm().maxDollarsPerVariantRun(), job.ids.size() * DOLLARS_PER_PROBLEM);
        CachedLlmClient.Budget budget = new CachedLlmClient.Budget(job.ids.size() * 8, cap);
        job.budget = budget;
        AiTasks tasks = new AiTasks(new CachedLlmClient(llm, paths.root().resolve("ai-cache"), budget));
        String model = checkModel();
        ExecutorService pool = Executors.newFixedThreadPool(properties.llm().concurrency());
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (Long id : job.ids) {
                futures.add(pool.submit(() -> one(job, tasks, id, model)));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception e) {
                    log.warn("AI 확인 작업 {} 한 문제 실패: {}", job.id, e.getMessage());
                }
            }
        } finally {
            pool.shutdownNow();
            synchronized (this) {
                running.removeAll(job.ids);
            }
            job.dollars = budget.dollars();
            job.finished = true;
            log.info("AI 확인 작업 {}: {}문제, 확인 필요 {}, ${}", job.id, job.ids.size(), job.flagged.size(),
                    String.format("%.3f", budget.dollars()));
        }
    }

    private void one(Job job, AiTasks tasks, long id, String model) {
        try {
            if (job.stoppedBy != null) {
                return;
            }
            PickedAiService.Work w = service.load(id);
            if (w == null || !w.any()) {
                return;
            }
            PickedAiService.Result r = PickedAiService.compute(tasks, w, model);
            boolean flagged;
            try {
                flagged = service.apply(id, r, model);
            } catch (ObjectOptimisticLockingFailureException e) {
                // 선생님이 같은 문제를 막 고쳤으면 한 번 더(결과는 확인 필요·기록만이라 덮어쓸 본문이 없다)
                flagged = service.apply(id, r, model);
            }
            if (flagged) {
                job.flag(id);
            }
        } catch (LlmBudgetException e) {
            job.stoppedBy = e.getMessage();
        } catch (RuntimeException e) {
            log.warn("AI 확인 실패(문제 {})", id, e);
        } finally {
            job.done.incrementAndGet();
        }
    }

    private static final class Job {
        final String id;
        final List<Long> ids;
        final AtomicInteger done = new AtomicInteger();
        private final List<Long> flagged = new ArrayList<>();
        volatile boolean finished;
        volatile boolean noKey;
        volatile String limit;
        volatile double dollars;
        volatile String stoppedBy;
        volatile CachedLlmClient.Budget budget;

        Job(String id, List<Long> ids) {
            this.id = id;
            this.ids = List.copyOf(ids);
        }

        synchronized void flag(long problemId) {
            flagged.add(problemId);
        }

        synchronized JobView view() {
            String state = noKey ? "NO_KEY" : limit != null ? "LIMIT" : finished ? "DONE" : "RUNNING";
            double spent = finished || budget == null ? dollars : budget.dollars();
            return new JobView(id, state, ids.size(), Math.min(done.get(), ids.size()), spent, limit != null ? limit : stoppedBy, ids,
                    List.copyOf(flagged));
        }
    }
}
