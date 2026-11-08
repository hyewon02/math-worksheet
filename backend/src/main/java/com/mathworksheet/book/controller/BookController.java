package com.mathworksheet.book.controller;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.FileKind;
import com.mathworksheet.book.service.BookImportService;
import com.mathworksheet.book.service.BookImportService.RangeEdit;
import com.mathworksheet.book.service.BookImportService.RegisterCommand;
import com.mathworksheet.book.service.BookImportService.TypeEdit;
import com.mathworksheet.book.service.BookImportService.Upload;
import com.mathworksheet.book.service.BookQueryService;
import com.mathworksheet.book.service.SourcePages;
import com.mathworksheet.book.service.BookQueryService.BookDetail;
import com.mathworksheet.book.service.BookQueryService.BookRow;
import com.mathworksheet.book.service.BookQueryService.StandardUnitView;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;

/** 책 등록·책 상세(설계서 7장). 오래 걸리는 단계(변환·분석)는 등록 작업 실행기가 처리하고, 화면은 상태를 다시 읽는다 */
@RestController
@RequestMapping("/api")
public class BookController {

    public record UnitEdit(String name, List<RangeEdit> ranges, List<Long> standardUnitIds) {
    }

    public record SectionConfirm(Map<Long, Boolean> included) {
    }

    public record TypeConfirm(Map<Long, TypeEdit> edits) {
    }

    private final BookImportService service;
    private final BookQueryService query;
    private final AppPaths paths;
    private final SourcePages sourcePages;

    public BookController(BookImportService service, BookQueryService query, AppPaths paths, SourcePages sourcePages) {
        this.sourcePages = sourcePages;
        this.service = service;
        this.query = query;
        this.paths = paths;
    }

    @GetMapping("/books")
    public List<BookRow> list() {
        return query.list();
    }

    @GetMapping("/books/{id}")
    public BookDetail detail(@PathVariable Long id) {
        return query.detail(id);
    }

    /**
     * 책 올리기(multipart). files와 kinds(PROBLEM / ANSWER / BOTH)는 같은 순서. answerFrom·answerTo는 BOTH 파일의 정답 쪽.
     */
    @PostMapping("/books")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> register(@RequestParam String title, @RequestParam BookKind kind,
                                      @RequestParam(required = false) String publisher, @RequestParam int grade,
                                      @RequestParam(required = false) Integer semester,
                                      @RequestPart("files") List<MultipartFile> files,
                                      @RequestParam("kinds") List<FileKind> kinds,
                                      @RequestParam(required = false) List<Integer> answerFrom,
                                      @RequestParam(required = false) List<Integer> answerTo) {
        if (files.size() != kinds.size()) {
            throw ApiException.badRequest("파일마다 종류(문제/정답)를 골라 주세요.");
        }
        List<Path> temps = new ArrayList<>();
        try {
            List<Upload> uploads = new ArrayList<>();
            for (int i = 0; i < files.size(); i++) {
                MultipartFile f = files.get(i);
                String name = f.getOriginalFilename() == null ? "책.pdf" : Path.of(f.getOriginalFilename()).getFileName().toString();
                if (!name.toLowerCase().endsWith(".pdf")) {
                    throw ApiException.badRequest("PDF 파일만 올릴 수 있습니다: " + name);
                }
                Path temp = Files.createTempFile(paths.work(), "upload-", ".pdf");
                temps.add(temp);
                f.transferTo(temp);
                uploads.add(new Upload(name, kinds.get(i), temp, at(answerFrom, i), at(answerTo, i)));
            }
            return Map.of("id", service.register(new RegisterCommand(title, kind, publisher, grade, semester), uploads));
        } catch (IOException e) {
            throw new UncheckedIOException("올린 파일을 저장할 수 없습니다", e);
        } finally {
            for (Path t : temps) {
                try {
                    Files.deleteIfExists(t);
                } catch (IOException ignored) {
                    // 임시 파일
                }
            }
        }
    }

    private static Integer at(List<Integer> list, int i) {
        Integer v = list == null || i >= list.size() ? null : list.get(i);
        return v == null || v <= 0 ? null : v;
    }

    @PutMapping("/books/{id}/units/{unitId}")
    public BookDetail editUnit(@PathVariable Long id, @PathVariable Long unitId, @RequestBody UnitEdit edit) {
        service.editUnit(id, unitId, edit.name(), edit.ranges(), edit.standardUnitIds());
        return query.detail(id);
    }

    @PostMapping("/books/{id}/units")
    public BookDetail addUnit(@PathVariable Long id, @RequestBody UnitEdit edit) {
        service.addUnit(id, edit.name(), edit.ranges());
        return query.detail(id);
    }

    @DeleteMapping("/books/{id}/units/{unitId}")
    public BookDetail deleteUnit(@PathVariable Long id, @PathVariable Long unitId) {
        service.deleteUnit(id, unitId);
        return query.detail(id);
    }

    /** 단원 표 확인 → 변환 시작(화면은 먼저 예상 쪽 수·비용을 보여 주고 확인받는다) */
    @PostMapping("/books/{id}/confirm-units")
    public BookDetail confirmUnits(@PathVariable Long id) {
        service.confirmUnits(id);
        return query.detail(id);
    }

    @PostMapping("/books/{id}/confirm-sections")
    public BookDetail confirmSections(@PathVariable Long id, @RequestBody SectionConfirm body) {
        service.confirmSections(id, body.included() == null ? Map.of() : new LinkedHashMap<>(body.included()));
        return query.detail(id);
    }

    @PostMapping("/books/{id}/confirm-types")
    public BookDetail confirmTypes(@PathVariable Long id, @RequestBody TypeConfirm body) {
        service.confirmTypes(id, body.edits() == null ? Map.of() : body.edits());
        return query.detail(id);
    }

    @PostMapping("/books/{id}/retry")
    public BookDetail retry(@PathVariable Long id) {
        service.retry(id);
        return query.detail(id);
    }

    /** 이미 등록한 책 다시 분석(6-2). 막히면 이유를 400으로 알린다 */
    @PostMapping("/books/{id}/reanalyze")
    public BookDetail reanalyze(@PathVariable Long id) {
        service.reanalyze(id);
        return query.detail(id);
    }

    @GetMapping("/standard-units")
    public List<StandardUnitView> standardUnits(@RequestParam int grade) {
        return query.standardUnits(grade);
    }

    /** 원본 쪽 그림(문제 고치기 팝업의 원본 보기). 파일 안 쪽 번호 */
    @GetMapping("/book-files/{fileId}/pages/{page}")
    public ResponseEntity<Resource> sourcePage(@PathVariable Long fileId, @PathVariable int page) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(1)))
                .body(new FileSystemResource(sourcePages.page(fileId, page)));
    }
}
