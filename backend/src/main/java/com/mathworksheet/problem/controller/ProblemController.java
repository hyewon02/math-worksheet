package com.mathworksheet.problem.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.common.LocalOnly;
import com.mathworksheet.common.PageResponse;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.repository.FigureRepository;
import com.mathworksheet.problem.service.ProblemDtos.AnswerUpdate;
import com.mathworksheet.problem.service.ProblemDtos.EditResult;
import com.mathworksheet.problem.service.ProblemDtos.ProblemEdit;
import com.mathworksheet.problem.service.ProblemDtos.ProblemView;
import com.mathworksheet.problem.service.ProblemDtos.SearchCondition;
import com.mathworksheet.problem.service.ProblemEditService;
import com.mathworksheet.problem.service.ProblemLifecycleService;
import com.mathworksheet.problem.service.ProblemService;
import com.mathworksheet.storage.ImageStorage;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api")
public class ProblemController {

    private final ProblemService service;
    private final FigureRepository figures;
    private final ImageStorage images;
    private final ProblemLifecycleService lifecycle;
    private final ProblemEditService editor;

    public ProblemController(ProblemService service, FigureRepository figures, ImageStorage images,
                             ProblemLifecycleService lifecycle, ProblemEditService editor) {
        this.editor = editor;
        this.service = service;
        this.figures = figures;
        this.images = images;
        this.lifecycle = lifecycle;
    }

    /**
     * 문제은행 목록. 예: /api/problems?textbook=○○문제집&type=CHOICE&q=등비수열&page=0&size=20.
     * status가 없으면 제외한 문제를 뺀 원본 문제(정상·확인 필요), 있으면 그 상태만
     */
    @GetMapping("/problems")
    public PageResponse<ProblemView> search(@RequestParam(required = false) String textbook,
                                            @RequestParam(required = false) String grade,
                                            @RequestParam(required = false) ProblemType type,
                                            @RequestParam(required = false) QualityStatus status,
                                            @RequestParam(required = false) Boolean answerMissing,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) Long bookId,
                                            @RequestParam(required = false) Long unitId,
                                            @RequestParam(required = false) Long typeId,
                                            @RequestParam(required = false) String difficulty,
                                            @RequestParam(required = false) Boolean variants,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.search(new SearchCondition(textbook, grade, type, status, answerMissing, q, bookId, unitId, typeId,
                difficulty, variants), page, size);
    }

    /** 문제 고르기 화면의 칩 숫자. 조건은 목록과 같다 */
    @GetMapping("/problems/facets")
    public com.mathworksheet.problem.service.ProblemDtos.Facets facets(@RequestParam(required = false) String textbook,
                                                                       @RequestParam(required = false) String grade,
                                                                       @RequestParam(required = false) ProblemType type,
                                                                       @RequestParam(required = false) QualityStatus status,
                                                                       @RequestParam(required = false) Boolean answerMissing,
                                                                       @RequestParam(required = false) String q,
                                                                       @RequestParam(required = false) Long bookId,
                                                                       @RequestParam(required = false) Long unitId,
                                                                       @RequestParam(required = false) Long typeId,
                                                                       @RequestParam(required = false) String difficulty,
                                                                       @RequestParam(required = false) Boolean variants) {
        return service.facets(new SearchCondition(textbook, grade, type, status, answerMissing, q, bookId, unitId, typeId,
                difficulty, variants));
    }

    /** 여러 문제를 한 번에(시험지 미리보기). 예: /api/problems/batch?ids=3,5,8. 없는 id는 빠진다 */
    @GetMapping("/problems/batch")
    public List<ProblemView> batch(@RequestParam List<Long> ids) {
        return service.batch(ids);
    }

    @GetMapping("/problems/{id}")
    public ProblemView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PatchMapping("/problems/{id}/answer")
    public ProblemView updateAnswer(@PathVariable Long id, @Valid @RequestBody AnswerUpdate request) {
        return service.updateAnswer(id, request);
    }

    /** 문제 고치기 팝업: 본문·보기·정답·해설 요약·채점 기준 */
    @PutMapping("/problems/{id}")
    public EditResult edit(@PathVariable Long id, @Valid @RequestBody ProblemEdit request) {
        return editor.edit(id, request);
    }

    /** 복제해서 변형: 새 문제 id. 화면은 그 문제의 고치기 팝업을 연다 */
    @PostMapping("/problems/{id}/variant")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> variant(@PathVariable Long id) {
        return Map.of("id", lifecycle.variant(id));
    }

    /** 합쳐진 문제 나누기: 새 문제 id. 글자는 바꾸지 않고 선생님이 정한 자리에서 나눈다 */
    @PostMapping("/problems/{id}/split")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> split(@PathVariable Long id,
                                   @Valid @RequestBody com.mathworksheet.problem.service.ProblemDtos.ProblemSplit request) {
        return Map.of("id", lifecycle.split(id, request));
    }

    /** 제외: 시험지에 쓰지 않는다(휴지통 대신, 설계서 14장) */
    @PostMapping("/problems/{id}/exclude")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void exclude(@PathVariable Long id) {
        lifecycle.exclude(id);
    }

    /** 다시 쓰기: 제외를 되돌린다 */
    @PostMapping("/problems/{id}/reuse")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reuse(@PathVariable Long id) {
        lifecycle.reuse(id);
    }

    /** 이상 없음: 확인 필요 표시를 없앤다 */
    @PostMapping("/problems/{id}/ok")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markNormal(@PathVariable Long id) {
        lifecycle.markNormal(id);
    }

    /** 문제 카드·미리보기에 쓰는 그림 */
    @GetMapping("/figures/{marker}")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> figure(@PathVariable String marker) throws IOException {
        Path file = figures.findByMarker(marker)
                .map(f -> images.resolve(f.getFilePath()))
                .filter(Files::exists)
                .orElseThrow(() -> ApiException.notFound("그림 파일을 찾을 수 없습니다."));
        String type = Files.probeContentType(file);
        return ResponseEntity.ok()
                .contentType(type == null ? MediaType.IMAGE_PNG : MediaType.parseMediaType(type))
                .cacheControl(CacheControl.noCache())
                .body(new FileSystemResource(file));
    }
}
