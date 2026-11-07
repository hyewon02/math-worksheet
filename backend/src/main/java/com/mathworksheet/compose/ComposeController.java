package com.mathworksheet.compose;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

/** 시험지 만들기: 문제 고르기·바꾸기. 고른 문제는 화면의 초안에 담기고, 시험지 저장은 기존 /api/worksheets */
@RestController
@RequestMapping("/api/compose")
public class ComposeController {

    private final SelectionService selection;
    private final com.mathworksheet.variant.VariantJobs variants;
    private final com.mathworksheet.pickai.PickedAiJobs pickedAi;

    public ComposeController(SelectionService selection, com.mathworksheet.variant.VariantJobs variants,
                             com.mathworksheet.pickai.PickedAiJobs pickedAi) {
        this.selection = selection;
        this.variants = variants;
        this.pickedAi = pickedAi;
    }

    /** 뽑힌 문제 AI 확인 시작(해설 요약·독립 풀이·본문 대조, 이미 한 문제는 건너뜀). 진행 상황은 GET으로 */
    @PostMapping("/ai-checks")
    public com.mathworksheet.pickai.PickedAiJobs.JobView startAiChecks(@RequestBody ComposeDtos.AiCheckRequest request) {
        return pickedAi.start(request.problemIds() == null ? java.util.List.of() : request.problemIds());
    }

    @org.springframework.web.bind.annotation.GetMapping("/ai-checks/{jobId}")
    public com.mathworksheet.pickai.PickedAiJobs.JobView aiCheck(@org.springframework.web.bind.annotation.PathVariable String jobId) {
        return pickedAi.view(jobId);
    }

    /** 유형 변형 연습지: 범위 안 유형마다 대표 문제 */
    @PostMapping("/representatives")
    public java.util.List<ComposeDtos.Representative> representatives(@Valid @RequestBody ComposeDtos.SelectRequest request) {
        return selection.representatives(request);
    }

    /** 변형 만들기 시작(저장된 변형을 먼저 쓰고 모자라면 AI로). 진행 상황은 GET으로 */
    @PostMapping("/variants")
    public java.util.Map<String, String> startVariants(@RequestBody ComposeDtos.VariantRequest request) {
        return java.util.Map.of("jobId", variants.start(request.items() == null ? java.util.List.of() : request.items(),
                request.exclude() == null ? java.util.List.of() : request.exclude()));
    }

    @org.springframework.web.bind.annotation.GetMapping("/variants/{jobId}")
    public com.mathworksheet.variant.VariantJobs.JobView variantJob(@org.springframework.web.bind.annotation.PathVariable String jobId) {
        return variants.view(jobId);
    }

    @PostMapping("/select")
    public ComposeDtos.SelectResult select(@Valid @RequestBody ComposeDtos.SelectRequest request) {
        return selection.select(request);
    }

    @PostMapping("/swap")
    public ProblemPicker.Swapped swap(@Valid @RequestBody ComposeDtos.SwapRequest request) {
        return selection.swap(request);
    }
}
