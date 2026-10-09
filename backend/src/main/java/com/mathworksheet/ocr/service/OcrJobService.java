package com.mathworksheet.ocr.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.OcrJobStatus;
import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.domain.UploadBatch;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.ocr.repository.OcrResultRepository;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.ocr.service.BatchDtos.JobView;
import com.mathworksheet.ocr.service.BatchDtos.OcrStartResult;
import com.mathworksheet.ocr.service.OcrBudget.Estimate;

/**
 * OCR 시작·실패 목록·재시도(설계서 5장 2단계). 실제 처리는 {@link OcrWorker}가 한다.
 * 월 한도를 넘게 되면 시작 전에 확인을 받는다(설계서 5장 1단계, 에스컬레이션).
 */
@Service
public class OcrJobService {

    private static final Logger log = LoggerFactory.getLogger(OcrJobService.class);

    private final PhotoRegistrationService registration;
    private final SourceImageRepository images;
    private final OcrJobRepository jobs;
    private final OcrResultRepository results;
    private final OcrBudget budget;
    private final ApplicationEventPublisher events;

    public OcrJobService(PhotoRegistrationService registration, SourceImageRepository images, OcrJobRepository jobs,
                         OcrResultRepository results, OcrBudget budget, ApplicationEventPublisher events) {
        this.registration = registration;
        this.images = images;
        this.jobs = jobs;
        this.results = results;
        this.budget = budget;
        this.events = events;
    }

    @Transactional
    public OcrStartResult start(Long batchId, boolean confirmOverLimit) {
        UploadBatch batch = registration.find(batchId);
        Set<Long> withJob = jobs.findByImageBatchId(batchId).stream()
                .map(j -> j.getImage().getId()).collect(Collectors.toSet());
        List<SourceImage> pending = images.findByBatchIdOrderBySortOrderAscIdAsc(batchId).stream()
                .filter(i -> !withJob.contains(i.getId()))
                .toList();
        Estimate estimate = budget.estimate(pending.size());
        if (pending.isEmpty()) {
            return new OcrStartResult(false, false, 0, "새로 OCR할 사진이 없습니다.", estimate);
        }
        if (estimate.overLimit() && !confirmOverLimit) {
            return new OcrStartResult(false, true, 0, "이번 달 예상 요금이 월 한도($" + estimate.limitUsd()
                    + ")를 넘게 됩니다. 그래도 진행할까요?", estimate);
        }
        for (SourceImage image : pending) {
            jobs.save(new OcrJob(image));
        }
        batch.markOcrRequested();
        events.publishEvent(new OcrQueuedEvent(batchId));
        log.info("OCR 시작: 묶음 {} 사진 {}장", batchId, pending.size());
        return new OcrStartResult(true, false, pending.size(), "사진 " + pending.size() + "장의 글자 읽기를 시작했습니다.",
                estimate);
    }

    /** 실패 목록에서 다시 시도. 같은 사진의 원문이 이미 있으면 Mathpix를 다시 부르지 않는다 */
    @Transactional
    public JobView retry(Long jobId) {
        OcrJob job = jobs.findById(jobId).orElseThrow(() -> ApiException.notFound("OCR 작업을 찾을 수 없습니다."));
        if (job.getStatus() != OcrJobStatus.FAILED) {
            throw ApiException.badRequest("실패한 작업만 다시 시도할 수 있습니다.");
        }
        job.retryByUser();
        return view(job);
    }

    @Transactional(readOnly = true)
    public List<JobView> list(OcrJobStatus status) {
        return jobs.findByStatusOrderByUpdatedAtDesc(status).stream().map(OcrJobService::view).toList();
    }

    /** 서버가 처리 도중 꺼졌다면 "처리 중"이 남는다. 켜질 때 대기로 돌려 이어서 처리한다 */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recoverInterrupted() {
        List<OcrJob> running = jobs.findByStatus(OcrJobStatus.RUNNING);
        for (OcrJob job : running) {
            if (results.existsByImageId(job.getImage().getId())) {
                job.succeed();
            } else {
                job.interrupted();
            }
        }
        if (!running.isEmpty()) {
            log.info("처리 중에 멈춘 OCR 작업 {}건을 이어서 처리합니다", running.size());
        }
    }

    static JobView view(OcrJob j) {
        SourceImage i = j.getImage();
        return new JobView(j.getId(), i.getId(), i.getBatch().getId(), i.getOriginalName(), i.getBatch().getTextbook(),
                j.getStatus().name(), j.getAttempts(), j.getErrorMessage(), j.isKeyProblem(), j.getUpdatedAt());
    }
}
