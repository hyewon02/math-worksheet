package com.mathworksheet.review;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mathworksheet.ocr.domain.OcrJobStatus;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.ocr.service.BatchDtos.BatchSummary;
import com.mathworksheet.ocr.service.PhotoRegistrationService;
import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.problem.repository.ProblemRepository;

/** 작업 현황 화면(설계서 7장): OCR 진행률, 실패, 나누기 대기, 검수 대기·보류·수식 변환 오류 개수 */
@RestController
public class WorkStatusController {

    private final OcrJobRepository jobs;
    private final ProblemRepository problems;
    private final PhotoRegistrationService registration;

    public WorkStatusController(OcrJobRepository jobs, ProblemRepository problems, PhotoRegistrationService registration) {
        this.jobs = jobs;
        this.problems = problems;
        this.registration = registration;
    }

    public record OcrCounts(long waiting, long running, long done, long failed) {
    }

    public record ReviewCounts(long reviewPending, long onHold, long convertError, long done) {
    }

    /** @param splitPending 글자 읽기는 끝났지만 나누기를 확정하지 않은 사진이 있는 등록 */
    public record WorkStatus(OcrCounts ocr, ReviewCounts review, List<BatchSummary> splitPending) {
    }

    @GetMapping("/api/work-status")
    @Transactional(readOnly = true)
    public WorkStatus status() {
        OcrCounts ocr = new OcrCounts(jobs.countByStatus(OcrJobStatus.WAITING), jobs.countByStatus(OcrJobStatus.RUNNING),
                jobs.countByStatus(OcrJobStatus.DONE), jobs.countByStatus(OcrJobStatus.FAILED));
        ReviewCounts review = new ReviewCounts(problems.countByReviewStatusAndDeletedAtIsNull(ReviewStatus.REVIEW_PENDING),
                problems.countByReviewStatusAndDeletedAtIsNull(ReviewStatus.ON_HOLD),
                problems.countByReviewStatusAndDeletedAtIsNull(ReviewStatus.CONVERT_ERROR),
                problems.countByReviewStatusAndDeletedAtIsNull(ReviewStatus.DONE));
        List<BatchSummary> splitPending = registration.recent().stream()
                .filter(b -> b.ocrDone() > b.splitConfirmed())
                .toList();
        return new WorkStatus(ocr, review, splitPending);
    }
}
