package com.mathworksheet.ocr.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.ocr.OcrEngine;
import com.mathworksheet.ocr.OcrException;
import com.mathworksheet.ocr.OcrResponse;
import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.OcrResult;
import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.ocr.repository.OcrResultRepository;
import com.mathworksheet.storage.ImageStorage;

/**
 * OCR 작업 처리기(설계서 5장 2단계). 작업 상태는 DB가 기준이고, 1초마다 처리할 수 있는 대기 작업을 가져와 스레드 풀에 넘긴다.
 * <p>
 * Mathpix 호출(수 초)은 트랜잭션 밖에서 한다. 일시 오류는 작업을 대기로 돌려 2초·4초 뒤 다시 하고(시도 3회까지),
 * 인증·결제 오류는 바로 실패 목록에 올린다. 원문은 손대지 않고 저장한다.
 */
@Component
public class OcrWorker {

    private static final Logger log = LoggerFactory.getLogger(OcrWorker.class);

    private final OcrEngine engine;
    private final OcrJobRepository jobs;
    private final OcrResultRepository results;
    private final ImageStorage storage;
    private final OcrBudget budget;
    private final ApplicationEventPublisher events;
    private final ExecutorService executor;
    private final TransactionTemplate tx;
    private final AppProperties.Ocr settings;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final ObjectMapper json = new ObjectMapper();

    public OcrWorker(OcrEngine engine, OcrJobRepository jobs, OcrResultRepository results, ImageStorage storage,
                     OcrBudget budget, ApplicationEventPublisher events, ExecutorService ocrExecutor,
                     PlatformTransactionManager transactionManager, AppProperties properties) {
        this.engine = engine;
        this.jobs = jobs;
        this.results = results;
        this.storage = storage;
        this.budget = budget;
        this.events = events;
        this.executor = ocrExecutor;
        this.tx = new TransactionTemplate(transactionManager);
        this.settings = properties.ocr();
    }

    /** 처리할 작업 하나. 트랜잭션 안에서 꺼내 둔 값 */
    record Claimed(Long jobId, Long imageId, String filePath) {
    }

    @Scheduled(fixedDelay = 1000, initialDelay = 3000)
    void poll() {
        if (!settings.worker()) {
            return;
        }
        int free = settings.workers() - inFlight.get();
        if (free <= 0) {
            return;
        }
        for (Claimed c : claim(free, LocalDateTime.now())) {
            inFlight.incrementAndGet();
            try {
                executor.submit(() -> {
                    try {
                        process(c);
                    } finally {
                        inFlight.decrementAndGet();
                    }
                });
            } catch (RejectedExecutionException e) {
                // 서버 종료 중. 처리 중으로 남은 작업은 다음 기동 때 대기로 돌아간다
                inFlight.decrementAndGet();
            }
        }
    }

    /**
     * 지금 처리할 수 있는 작업을 모두 이 스레드에서 차례로 처리한다. 테스트와 개발용 확인에 쓴다.
     *
     * @return 처리한 작업 수
     */
    public int runPending(LocalDateTime now) {
        int count = 0;
        List<Claimed> batch;
        while (!(batch = claim(1, now)).isEmpty()) {
            process(batch.get(0));
            count++;
        }
        return count;
    }

    List<Claimed> claim(int max, LocalDateTime now) {
        return tx.execute(status -> jobs.findRunnable(now, PageRequest.of(0, max)).stream().map(j -> {
            j.start();
            return new Claimed(j.getId(), j.getImage().getId(), j.getImage().getFilePath());
        }).toList());
    }

    void process(Claimed c) {
        // 같은 사진의 원문이 이미 있으면 다시 부르지 않는다(요금)
        if (Boolean.TRUE.equals(tx.execute(s -> results.existsByImageId(c.imageId())))) {
            tx.executeWithoutResult(s -> jobs.findById(c.jobId()).ifPresent(OcrJob::succeed));
            return;
        }
        OcrResponse response;
        try {
            response = engine.recognize(storage.resolve(c.filePath()));
        } catch (OcrException e) {
            log.warn("OCR 실패(사진 {}): {}", c.imageId(), e.getMessage());
            tx.executeWithoutResult(s -> jobs.findById(c.jobId())
                    .ifPresent(j -> j.fail(e.getMessage(), e.isRetryable(), e.isKeyProblem(), LocalDateTime.now())));
            return;
        } catch (RuntimeException e) {
            log.error("OCR 처리 중 예상하지 못한 오류(사진 {})", c.imageId(), e);
            tx.executeWithoutResult(s -> jobs.findById(c.jobId())
                    .ifPresent(j -> j.fail("사진을 처리하지 못했습니다: " + e.getMessage(), false, false, LocalDateTime.now())));
            return;
        }
        try {
            tx.executeWithoutResult(s -> save(c, response));
        } catch (RuntimeException e) {
            // 저장이 롤백되면 작업이 "처리 중"에 묶이지 않게 실패로 돌린다. 다시 시도하면 Mathpix를 한 번 더 부른다
            log.error("OCR 결과 저장 실패(사진 {})", c.imageId(), e);
            tx.executeWithoutResult(s -> jobs.findById(c.jobId())
                    .ifPresent(j -> j.fail("읽은 결과를 저장하지 못했습니다. 다시 시도해 주세요.", false, false, LocalDateTime.now())));
        }
    }

    private void save(Claimed c, OcrResponse response) {
        OcrJob job = jobs.findById(c.jobId()).orElseThrow();
        SourceImage image = job.getImage();
        results.save(new OcrResult(image, engine.name(), response.rawJson(), response.text(), response.lineData()));
        Size size = size(response.rawJson());
        if (size != null) {
            image.measured(size.width(), size.height());
        }
        if (engine.billable()) {
            budget.record(textLines(response.lineData()));
        }
        job.succeed();
        events.publishEvent(new OcrCompletedEvent(image.getId()));
    }

    private record Size(int width, int height) {
    }

    private Size size(String rawJson) {
        try {
            JsonNode root = json.readTree(rawJson);
            return root.has("image_width") && root.has("image_height")
                    ? new Size(root.get("image_width").asInt(), root.get("image_height").asInt())
                    : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 페이지 요금 추정에 쓰는 글자 줄 수: 원문에 들어간(included) 줄 중 글자가 있는 것 */
    int textLines(String lineData) {
        if (lineData == null) {
            return 0;
        }
        try {
            int n = 0;
            for (JsonNode line : json.readTree(lineData)) {
                if (line.path("included").asBoolean(false) && !line.path("text").asText("").isBlank()) {
                    n++;
                }
            }
            return n;
        } catch (Exception e) {
            return 0;
        }
    }
}
