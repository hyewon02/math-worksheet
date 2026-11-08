package com.mathworksheet.problem.figure;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.figure.FigureDtos.FigureChange;
import com.mathworksheet.problem.figure.FigureDtos.FigureResult;

import jakarta.validation.Valid;

/** 문제 그림 올리기·크기·빼기. 그림 파일 보기는 {@code GET /api/figures/{marker}}(ProblemController) */
@RestController
@RequestMapping("/api/problems/{id}/figures")
public class FigureController {

    private final FigureService figures;

    public FigureController(FigureService figures) {
        this.figures = figures;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FigureResult upload(@PathVariable Long id, @RequestPart("file") MultipartFile file,
                               @RequestParam Long version,
                               @RequestParam(required = false) Integer displayWidth,
                               @RequestParam(defaultValue = "false") boolean groupStem) {
        return figures.upload(id, version, file, displayWidth, groupStem);
    }

    @PatchMapping("/{marker}")
    public FigureResult resize(@PathVariable Long id, @PathVariable String marker,
                               @Valid @RequestBody FigureChange request) {
        if (Boolean.TRUE.equals(request.original())) {
            return figures.restoreOriginal(id, request.version(), marker);
        }
        if (request.displayWidth() == null) {
            throw ApiException.badRequest("그림 크기를 골라 주세요.");
        }
        return figures.resize(id, request.version(), marker, request.displayWidth());
    }

    /** @return 그림을 빼서 올라간 문제 version */
    @DeleteMapping("/{marker}")
    public Map<String, Long> remove(@PathVariable Long id, @PathVariable String marker, @RequestParam Long version) {
        return Map.of("version", figures.remove(id, version, marker));
    }
}
