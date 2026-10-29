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

    public ComposeController(SelectionService selection) {
        this.selection = selection;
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
