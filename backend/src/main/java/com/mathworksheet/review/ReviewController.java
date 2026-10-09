package com.mathworksheet.review;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.review.ReviewDtos.CompleteResult;
import com.mathworksheet.review.ReviewDtos.HoldRequest;
import com.mathworksheet.review.ReviewDtos.ReviewEdit;
import com.mathworksheet.review.ReviewDtos.ReviewSummary;
import com.mathworksheet.review.ReviewDtos.ReviewView;

import jakarta.validation.Valid;

/** 검수 화면 ② 문제별 단계(설계서 7장) */
@RestController
@RequestMapping("/api/review")
public class ReviewController {

    private final ReviewService service;

    public ReviewController(ReviewService service) {
        this.service = service;
    }

    /** 다음 검수 대기 문제. 없으면 {"id": null} */
    @GetMapping("/next")
    public Map<String, Long> next(@RequestParam(required = false) Long after) {
        Long id = service.nextId(after);
        return id == null ? java.util.Collections.singletonMap("id", null) : Map.of("id", id);
    }

    /** 상태별 목록(작업 현황): REVIEW_PENDING, ON_HOLD, CONVERT_ERROR */
    @GetMapping("/problems")
    public List<ReviewSummary> list(@RequestParam ReviewStatus status) {
        return service.list(status);
    }

    @GetMapping("/problems/{id}")
    public ReviewView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PutMapping("/problems/{id}")
    public ReviewView save(@PathVariable Long id, @Valid @RequestBody ReviewEdit request) {
        return service.save(id, request);
    }

    @PostMapping("/problems/{id}/hold")
    public ReviewView hold(@PathVariable Long id, @Valid @RequestBody HoldRequest request) {
        return service.hold(id, request);
    }

    @PostMapping("/problems/{id}/complete")
    public ResponseEntity<CompleteResult> complete(@PathVariable Long id, @Valid @RequestBody ReviewEdit request) {
        return ResponseEntity.ok(service.complete(id, request));
    }
}
