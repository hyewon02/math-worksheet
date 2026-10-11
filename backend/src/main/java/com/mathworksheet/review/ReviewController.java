package com.mathworksheet.review;

import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.review.ReviewDtos.CompleteResult;
import com.mathworksheet.review.ReviewDtos.CropRequest;
import com.mathworksheet.review.ReviewDtos.FigureChange;
import com.mathworksheet.review.ReviewDtos.FigureEdit;
import com.mathworksheet.review.ReviewDtos.FigureResult;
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
    private final FigureService figures;

    public ReviewController(ReviewService service, FigureService figures) {
        this.service = service;
        this.figures = figures;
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

    // ---------- 그림 넣기 ----------

    /** 원본 사진에서 영역을 잘라 그림으로 넣는다. 본문 표시는 화면 편집기가 넣는다 */
    @PostMapping("/problems/{id}/figures/crop")
    public FigureResult crop(@PathVariable Long id, @Valid @RequestBody CropRequest request) {
        return figures.crop(id, request.version(), request.imageId(), request.box(), request.displayWidth(),
                request.groupStem(), request.cleanup());
    }

    /** 원본 사진에 없는 그림을 파일로 올린다 */
    @PostMapping(path = "/problems/{id}/figures/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FigureResult upload(@PathVariable Long id, @RequestPart("file") MultipartFile file,
                               @RequestParam Long version,
                               @RequestParam(required = false) Integer displayWidth,
                               @RequestParam(defaultValue = "false") boolean groupStem) {
        return figures.upload(id, version, file, displayWidth, groupStem);
    }

    @PatchMapping("/problems/{id}/figures/{marker}")
    public FigureResult resize(@PathVariable Long id, @PathVariable String marker,
                               @Valid @RequestBody FigureChange request) {
        if (request.displayWidth() == null) {
            throw com.mathworksheet.common.ApiException.badRequest("그림 크기를 골라 주세요.");
        }
        return figures.resize(id, request.version(), marker, request.displayWidth());
    }

    /** 손질 미리보기(저장하지 않음) */
    @PostMapping(path = "/problems/{id}/figures/{marker}/preview", produces = MediaType.IMAGE_PNG_VALUE)
    public byte[] previewEdit(@PathVariable Long id, @PathVariable String marker, @RequestBody FigureRecipe recipe) {
        return figures.preview(id, marker, recipe);
    }

    /** 손질 저장. 처음 그림은 남고 손질한 그림을 새 파일로 쓴다 */
    @PutMapping("/problems/{id}/figures/{marker}/edit")
    public FigureResult edit(@PathVariable Long id, @PathVariable String marker, @Valid @RequestBody FigureEdit request) {
        return figures.edit(id, request.version(), marker, request.recipe());
    }

    /** 처음 잘라내거나 올린 그림(손질 전) */
    @GetMapping("/problems/{id}/figures/{marker}/original")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> original(@PathVariable Long id,
                                                                                              @PathVariable String marker) {
        return org.springframework.http.ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(org.springframework.http.CacheControl.noCache())
                .body(new org.springframework.core.io.FileSystemResource(figures.original(id, marker)));
    }

    /** @return 그림을 빼서 올라간 문제 version */
    @DeleteMapping("/problems/{id}/figures/{marker}")
    public Map<String, Long> remove(@PathVariable Long id, @PathVariable String marker, @RequestParam Long version) {
        return Map.of("version", figures.remove(id, version, marker));
    }
}
