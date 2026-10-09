package com.mathworksheet.ocr.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.common.LocalOnly;
import com.mathworksheet.ocr.domain.OcrJobStatus;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.ocr.service.BatchDtos.BatchSummary;
import com.mathworksheet.ocr.service.BatchDtos.BatchView;
import com.mathworksheet.ocr.service.BatchDtos.FolderCheck;
import com.mathworksheet.ocr.service.BatchDtos.FolderRegistration;
import com.mathworksheet.ocr.service.BatchDtos.FolderRequest;
import com.mathworksheet.ocr.service.BatchDtos.JobView;
import com.mathworksheet.ocr.service.BatchDtos.OcrStartRequest;
import com.mathworksheet.ocr.service.BatchDtos.OcrStartResult;
import com.mathworksheet.ocr.service.BatchDtos.PathGuess;
import com.mathworksheet.ocr.service.OcrJobService;
import com.mathworksheet.ocr.service.PhotoRegistrationService;
import com.mathworksheet.storage.ImageStorage;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** 사진 등록과 OCR 작업(설계서 7장 "사진 등록", "작업 현황") */
@RestController
@RequestMapping("/api")
public class BatchController {

    private final PhotoRegistrationService registration;
    private final OcrJobService ocr;
    private final SourceImageRepository images;
    private final ImageStorage storage;

    public BatchController(PhotoRegistrationService registration, OcrJobService ocr, SourceImageRepository images,
                           ImageStorage storage) {
        this.registration = registration;
        this.ocr = ocr;
        this.images = images;
        this.storage = storage;
    }

    // ---------- 등록 전 ----------

    /** 교재명 자동완성 */
    @GetMapping("/textbooks")
    public List<String> textbooks(@RequestParam(required = false) String q) {
        return registration.textbooks(q);
    }

    /** 입력한 교재명이 기존 교재와 띄어쓰기만 다르면 {"similar": "기존 이름"} */
    @GetMapping("/textbooks/similar")
    public Map<String, String> similar(@RequestParam String name) {
        return registration.similarTextbook(name).map(s -> Map.of("similar", s)).orElse(Map.of());
    }

    /** 브라우저 폴더 업로드: webkitRelativePath(파일 하나)에서 학년·교재명 읽기 */
    @GetMapping("/batches/guess")
    public PathGuess guess(@RequestParam String relativePath) {
        return registration.guess(relativePath, true);
    }

    /** 서버 PC 폴더 확인: 사진 목록, 거부·중복 파일, 학년·교재명, 예상 요금 */
    @PostMapping("/batches/folder-check")
    public FolderCheck checkFolder(@Valid @RequestBody FolderRequest request, HttpServletRequest http) {
        LocalOnly.require(http, "폴더 경로로 등록하기");
        return registration.checkFolder(request.folderPath());
    }

    // ---------- 등록 ----------

    @PostMapping("/batches/folder")
    public BatchView registerFolder(@Valid @RequestBody FolderRegistration request, HttpServletRequest http) {
        LocalOnly.require(http, "폴더 경로로 등록하기");
        return registration.registerFolder(request.folderPath(), request.textbook(), request.grade());
    }

    /** 다른 PC: 폴더 선택으로 올린 사진들 */
    @PostMapping(path = "/batches/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BatchView upload(@RequestPart("files") List<MultipartFile> files,
                            @RequestParam String textbook,
                            @RequestParam String grade,
                            @RequestParam(required = false) String folderName) {
        return registration.registerUploads(files, textbook, grade, folderName);
    }

    @GetMapping("/batches")
    public List<BatchSummary> recent() {
        return registration.recent();
    }

    @GetMapping("/batches/{id}")
    public BatchView get(@PathVariable Long id) {
        return registration.get(id);
    }

    // ---------- OCR ----------

    @PostMapping("/batches/{id}/ocr")
    public OcrStartResult startOcr(@PathVariable Long id, @RequestBody(required = false) OcrStartRequest request) {
        return ocr.start(id, request != null && request.confirmOverLimit());
    }

    /** 실패 목록(작업 현황 화면) */
    @GetMapping("/ocr/jobs")
    public List<JobView> jobs(@RequestParam(defaultValue = "FAILED") OcrJobStatus status) {
        return ocr.list(status);
    }

    @PostMapping("/ocr/jobs/{id}/retry")
    public JobView retry(@PathVariable Long id) {
        return ocr.retry(id);
    }

    /** 등록한 사진(검수 화면의 원본) */
    @GetMapping("/images/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> image(@PathVariable Long id) throws IOException {
        Path file = images.findById(id)
                .filter(i -> !i.getFilePath().isEmpty())
                .map(i -> storage.resolve(i.getFilePath()))
                .filter(Files::exists)
                .orElseThrow(() -> ApiException.notFound("사진 파일을 찾을 수 없습니다."));
        String type = Files.probeContentType(file);
        return ResponseEntity.ok()
                .contentType(type == null ? MediaType.IMAGE_JPEG : MediaType.parseMediaType(type))
                .cacheControl(CacheControl.noCache())
                .body(new FileSystemResource(file));
    }
}
