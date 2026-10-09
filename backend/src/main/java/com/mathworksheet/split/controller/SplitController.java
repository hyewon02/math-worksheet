package com.mathworksheet.split.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mathworksheet.split.service.SplitDtos.ConfirmRequest;
import com.mathworksheet.split.service.SplitDtos.ConfirmResult;
import com.mathworksheet.split.service.SplitDtos.SaveRequest;
import com.mathworksheet.split.service.SplitDtos.SplitView;
import com.mathworksheet.split.service.SplitService;

import jakarta.validation.Valid;

/** 검수 화면 ① 나누기 단계(설계서 7장): 경계 조정, 합치기, 묶음 지정, 확정 */
@RestController
@RequestMapping("/api/batches/{batchId}/split")
public class SplitController {

    private final SplitService service;

    public SplitController(SplitService service) {
        this.service = service;
    }

    @GetMapping
    public SplitView get(@PathVariable Long batchId) {
        return service.view(batchId);
    }

    /** 화면에서 고친 나누기 결과를 통째로 저장한다. version이 다르면 409(다른 선생님이 먼저 고침) */
    @PutMapping
    public SplitView save(@PathVariable Long batchId, @Valid @RequestBody SaveRequest request) {
        return service.save(batchId, request.version(), request.draft());
    }

    @PostMapping("/confirm")
    public ConfirmResult confirm(@PathVariable Long batchId, @Valid @RequestBody ConfirmRequest request) {
        return service.confirm(batchId, request);
    }
}
