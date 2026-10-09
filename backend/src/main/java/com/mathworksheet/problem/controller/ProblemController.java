package com.mathworksheet.problem.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.common.LocalOnly;
import com.mathworksheet.common.PageResponse;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.Tag;
import com.mathworksheet.problem.repository.FigureRepository;
import com.mathworksheet.problem.repository.TagRepository;
import com.mathworksheet.problem.service.ProblemDtos.AnswerUpdate;
import com.mathworksheet.problem.service.ProblemDtos.ProblemView;
import com.mathworksheet.problem.service.ProblemDtos.SearchCondition;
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
    private final TagRepository tags;
    private final ProblemLifecycleService lifecycle;

    public ProblemController(ProblemService service, FigureRepository figures, ImageStorage images, TagRepository tags,
                             ProblemLifecycleService lifecycle) {
        this.service = service;
        this.figures = figures;
        this.images = images;
        this.tags = tags;
        this.lifecycle = lifecycle;
    }

    /** 문제은행 목록. 예: /api/problems?textbook=쎈&type=CHOICE&q=등비수열&page=0&size=20 */
    @GetMapping("/problems")
    public PageResponse<ProblemView> search(@RequestParam(required = false) String textbook,
                                            @RequestParam(required = false) String grade,
                                            @RequestParam(required = false) ProblemType type,
                                            @RequestParam(required = false) String tag,
                                            @RequestParam(required = false) Boolean answerMissing,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.search(new SearchCondition(textbook, grade, type, tag, answerMissing, q), page, size);
    }

    @GetMapping("/problems/{id}")
    public ProblemView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PatchMapping("/problems/{id}/answer")
    public ProblemView updateAnswer(@PathVariable Long id, @Valid @RequestBody AnswerUpdate request) {
        return service.updateAnswer(id, request);
    }

    /** 복제해서 변형: 새 문제 id. 화면은 그 문제의 검수 화면을 연다 */
    @PostMapping("/problems/{id}/variant")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> variant(@PathVariable Long id) {
        return Map.of("id", lifecycle.variant(id));
    }

    /** 휴지통으로(서버 PC 전용, 설계서 10장) */
    @DeleteMapping("/problems/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, HttpServletRequest http) {
        LocalOnly.require(http, "문제 삭제");
        lifecycle.moveToTrash(id);
    }

    @PostMapping("/problems/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@PathVariable Long id, HttpServletRequest http) {
        LocalOnly.require(http, "휴지통 복구");
        lifecycle.restore(id);
    }

    /**
     * 휴지통 한 줄.
     *
     * @param purgeAt 이 날 이후 실제로 지워짐
     */
    public record TrashItem(Long id, String textbook, String originalNumber, String preview, LocalDateTime deletedAt,
                            LocalDateTime purgeAt) {
    }

    @GetMapping("/trash")
    public List<TrashItem> trash(HttpServletRequest http) {
        LocalOnly.require(http, "휴지통");
        return lifecycle.trash().stream().map(p -> new TrashItem(p.getId(), p.getTextbook(), p.getOriginalNumber(),
                preview(p.getBodyMarkdown()), p.getDeletedAt(), p.getDeletedAt().plusDays(30))).toList();
    }

    private static String preview(String body) {
        String oneLine = body.replace('\n', ' ');
        return oneLine.length() <= 60 ? oneLine : oneLine.substring(0, 60) + "…";
    }

    /** 태그 자동완성(설계서 5장 4단계: 이전 태그를 자동완성) */
    @GetMapping("/tags")
    @Transactional(readOnly = true)
    public List<String> tags(@RequestParam(defaultValue = "") String q) {
        return tags.findTop20ByNameContainingOrderByNameAsc(q.strip()).stream().map(Tag::getName).toList();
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
