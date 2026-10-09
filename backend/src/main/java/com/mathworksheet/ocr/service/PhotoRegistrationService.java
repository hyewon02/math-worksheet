package com.mathworksheet.ocr.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.domain.UploadBatch;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.ocr.repository.UploadBatchRepository;
import com.mathworksheet.ocr.service.BatchDtos.BatchSummary;
import com.mathworksheet.ocr.service.BatchDtos.BatchView;
import com.mathworksheet.ocr.service.BatchDtos.FolderCheck;
import com.mathworksheet.ocr.service.BatchDtos.ImageView;
import com.mathworksheet.ocr.service.BatchDtos.PathGuess;
import com.mathworksheet.ocr.service.BatchDtos.Skipped;
import com.mathworksheet.storage.ImageStorage;

/**
 * 사진 등록(설계서 5장 1단계). 등록 한 번이 업로드 묶음 하나다. 등록만 하고 OCR은 따로 시작한다(예상 요금 확인 뒤).
 * <p>
 * 서버 PC는 폴더 경로로, 다른 PC는 브라우저 폴더 선택 업로드로 등록한다. 같은 사진(SHA-256)은 다시 등록하지 않아
 * OCR 요금이 두 번 들지 않는다.
 */
@Service
public class PhotoRegistrationService {

    static final int RECENT_BATCHES = 50;

    private final UploadBatchRepository batches;
    private final SourceImageRepository images;
    private final OcrJobRepository jobs;
    private final ImageStorage storage;
    private final OcrBudget budget;

    public PhotoRegistrationService(UploadBatchRepository batches, SourceImageRepository images, OcrJobRepository jobs,
                                    ImageStorage storage, OcrBudget budget) {
        this.batches = batches;
        this.images = images;
        this.jobs = jobs;
        this.storage = storage;
        this.budget = budget;
    }

    /** 등록할 파일 하나. 내용은 등록할 때 한 번만 읽는다 */
    interface Incoming {
        String name();

        byte[] read() throws IOException;
    }

    // ---------- 등록 전 확인 ----------

    @Transactional(readOnly = true)
    public PathGuess guess(String path, boolean includesFile) {
        PhotoFolderRule.Guess g = PhotoFolderRule.guess(PhotoFolderRule.directories(path, includesFile));
        String similar = PhotoFolderRule.similarTextbook(g.textbook(), batches.findAllTextbooks()).orElse(null);
        return new PathGuess(g.grade(), g.textbook(), similar);
    }

    /** 입력한 교재명이 기존 교재와 띄어쓰기만 다르면 그 이름 */
    @Transactional(readOnly = true)
    public Optional<String> similarTextbook(String textbook) {
        return PhotoFolderRule.similarTextbook(textbook, batches.findAllTextbooks());
    }

    @Transactional(readOnly = true)
    public List<String> textbooks(String q) {
        String key = q == null ? "" : q.strip();
        return batches.findAllTextbooks().stream()
                .filter(t -> key.isEmpty() || t.contains(key))
                .sorted()
                .limit(20)
                .toList();
    }

    @Transactional(readOnly = true)
    public FolderCheck checkFolder(String folderPath) {
        Path folder = folder(folderPath);
        List<Incoming> files = listFolder(folder);
        List<Skipped> skipped = new ArrayList<>();
        List<String> accepted = new ArrayList<>();
        Map<String, String> seen = new HashMap<>();
        for (Incoming f : files) {
            Optional<String> rejection = PhotoFolderRule.rejection(f.name());
            if (rejection.isPresent()) {
                skipped.add(new Skipped(f.name(), rejection.get()));
                continue;
            }
            String sha = sha256(read(f));
            Optional<String> duplicate = duplicateReason(sha, seen);
            if (duplicate.isPresent()) {
                skipped.add(new Skipped(f.name(), duplicate.get()));
                continue;
            }
            seen.put(sha, f.name());
            accepted.add(f.name());
        }
        return new FolderCheck(folder.getFileName().toString(), guess(folder.toString(), false), accepted, skipped,
                budget.estimate(accepted.size()));
    }

    // ---------- 등록 ----------

    @Transactional
    public BatchView registerFolder(String folderPath, String textbook, String grade) {
        Path folder = folder(folderPath);
        return register(listFolder(folder), textbook, grade, folder.getFileName().toString());
    }

    @Transactional
    public BatchView registerUploads(List<MultipartFile> files, String textbook, String grade, String folderName) {
        List<Incoming> incoming = new ArrayList<>();
        for (MultipartFile file : files) {
            String name = PhotoFolderRule.baseName(file.getOriginalFilename() == null ? "" : file.getOriginalFilename());
            incoming.add(new Incoming() {
                @Override
                public String name() {
                    return name;
                }

                @Override
                public byte[] read() throws IOException {
                    return file.getBytes();
                }
            });
        }
        return register(incoming, textbook, grade, folderName);
    }

    private BatchView register(List<Incoming> files, String textbook, String grade, String folderName) {
        if (textbook == null || textbook.isBlank()) {
            throw ApiException.badRequest("교재명을 입력해 주세요.");
        }
        if (grade == null || !PhotoFolderRule.GRADES.contains(grade.strip())) {
            throw ApiException.badRequest("학년을 골라 주세요(중1~고3, 기타).");
        }
        List<Incoming> sorted = files.stream().sorted(Comparator.comparing(Incoming::name, PhotoFolderRule.FILE_NAME_ORDER)).toList();

        UploadBatch batch = batches.save(new UploadBatch(textbook.strip(), grade.strip(), blankToNull(folderName)));
        List<Skipped> skipped = new ArrayList<>();
        Map<String, String> seen = new HashMap<>();
        int order = 0;
        for (Incoming f : sorted) {
            Optional<String> rejection = PhotoFolderRule.rejection(f.name());
            if (rejection.isPresent()) {
                skipped.add(new Skipped(f.name(), rejection.get()));
                continue;
            }
            byte[] content = read(f);
            String sha = sha256(content);
            Optional<String> duplicate = duplicateReason(sha, seen);
            if (duplicate.isPresent()) {
                skipped.add(new Skipped(f.name(), duplicate.get()));
                continue;
            }
            seen.put(sha, f.name());
            SourceImage image = images.save(new SourceImage(batch, sha, f.name(), ++order));
            image.storedAt(storage.saveOriginal(image.getId(), PhotoFolderRule.storedExtension(f.name()),
                    new ByteArrayInputStream(content)));
        }
        if (order == 0) {
            throw ApiException.badRequest("등록할 수 있는 사진이 없습니다. "
                    + (skipped.isEmpty() ? "" : skipped.get(0).name() + ": " + skipped.get(0).reason()));
        }
        images.flush();
        return view(batch, skipped);
    }

    /** 이미 등록된 사진이거나 같은 등록 안에서 겹치는 사진이면 그 이유 */
    private Optional<String> duplicateReason(String sha, Map<String, String> seen) {
        if (seen.containsKey(sha)) {
            return Optional.of("'" + seen.get(sha) + "'과 같은 사진입니다.");
        }
        return images.findBySha256(sha).map(existing -> "이미 등록한 사진입니다(" + existing.getBatch().getTextbook()
                + ", " + existing.getOriginalName() + "). 다시 OCR하지 않습니다.");
    }

    // ---------- 조회 ----------

    @Transactional(readOnly = true)
    public BatchView get(Long id) {
        return view(find(id), List.of());
    }

    @Transactional(readOnly = true)
    public List<BatchSummary> recent() {
        return batches.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(0, RECENT_BATCHES)).stream().map(b -> {
            List<SourceImage> list = images.findByBatchIdOrderBySortOrderAscIdAsc(b.getId());
            Map<Long, OcrJob> byImage = jobsByImage(b.getId());
            int done = 0;
            int failed = 0;
            for (OcrJob j : byImage.values()) {
                switch (j.getStatus()) {
                    case DONE -> done++;
                    case FAILED -> failed++;
                    default -> {
                    }
                }
            }
            int confirmed = (int) list.stream().filter(SourceImage::isSplitConfirmed).count();
            return new BatchSummary(b.getId(), b.getTextbook(), b.getGrade(), b.getFolderName(), b.getCreatedAt(),
                    list.size(), done, failed, confirmed, list.size() - byImage.size());
        }).toList();
    }

    public UploadBatch find(Long id) {
        return batches.findById(id).orElseThrow(() -> ApiException.notFound("사진 등록 기록을 찾을 수 없습니다."));
    }

    BatchView view(UploadBatch batch, List<Skipped> skipped) {
        List<SourceImage> list = images.findByBatchIdOrderBySortOrderAscIdAsc(batch.getId());
        Map<Long, OcrJob> byImage = jobsByImage(batch.getId());
        List<ImageView> views = list.stream().map(i -> {
            OcrJob j = byImage.get(i.getId());
            return new ImageView(i.getId(), i.getOriginalName(), imageUrl(i.getId()), i.getWidth(), i.getHeight(),
                    j == null ? "NOT_STARTED" : j.getStatus().name(), j == null ? 0 : j.getAttempts(),
                    j == null ? null : j.getErrorMessage(), j != null && j.isKeyProblem(), i.isSplitConfirmed());
        }).toList();
        int notStarted = (int) views.stream().filter(v -> "NOT_STARTED".equals(v.ocrStatus())).count();
        return new BatchView(batch.getId(), batch.getTextbook(), batch.getGrade(), batch.getFolderName(),
                batch.getCreatedAt(), batch.isOcrRequested(), views, skipped, budget.estimate(notStarted));
    }

    public static String imageUrl(Long imageId) {
        return "/api/images/" + imageId;
    }

    private Map<Long, OcrJob> jobsByImage(Long batchId) {
        Map<Long, OcrJob> map = new LinkedHashMap<>();
        for (OcrJob j : jobs.findByImageBatchId(batchId)) {
            map.put(j.getImage().getId(), j);
        }
        return map;
    }

    // ---------- 파일 ----------

    private static Path folder(String folderPath) {
        Path folder;
        try {
            folder = Path.of(folderPath.strip().replaceAll("^\"|\"$", ""));
        } catch (RuntimeException e) {
            throw ApiException.badRequest("폴더 경로를 읽을 수 없습니다. 탐색기 주소 표시줄의 경로를 그대로 붙여넣어 주세요.");
        }
        if (!Files.isDirectory(folder)) {
            throw ApiException.badRequest("폴더를 찾을 수 없습니다: " + folderPath.strip());
        }
        return folder.toAbsolutePath().normalize();
    }

    /** 폴더 바로 아래 파일만(하위 폴더는 다른 등록 단위다) */
    private static List<Incoming> listFolder(Path folder) {
        try (Stream<Path> list = Files.list(folder)) {
            return list.filter(Files::isRegularFile)
                    .map(p -> (Incoming) new Incoming() {
                        @Override
                        public String name() {
                            return p.getFileName().toString();
                        }

                        @Override
                        public byte[] read() throws IOException {
                            return Files.readAllBytes(p);
                        }
                    })
                    .sorted(Comparator.comparing(Incoming::name, PhotoFolderRule.FILE_NAME_ORDER))
                    .toList();
        } catch (IOException e) {
            throw ApiException.badRequest("폴더를 읽을 수 없습니다: " + folder);
        }
    }

    private static byte[] read(Incoming f) {
        try {
            return f.read();
        } catch (IOException e) {
            throw new UncheckedIOException("사진을 읽을 수 없습니다: " + f.name(), e);
        }
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
