package com.mathworksheet.book.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.BookPage;
import com.mathworksheet.book.domain.FileKind;
import com.mathworksheet.book.domain.ImportState;
import com.mathworksheet.book.domain.PdfConversion;
import com.mathworksheet.book.domain.Publisher;
import com.mathworksheet.book.domain.RangeKind;
import com.mathworksheet.book.domain.Section;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.SectionKind;
import com.mathworksheet.book.domain.TextLayer;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.domain.UnitRange;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.book.repository.BookImportRepository;
import com.mathworksheet.book.repository.BookPageRepository;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.PdfConversionRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.SectionRepository;
import com.mathworksheet.book.repository.UnitRangeRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.pdf.PageInputs;
import com.mathworksheet.pdf.convert.PdfConverter;
import com.mathworksheet.pdf.inspect.PdfInspector;
import com.mathworksheet.pdf.inspect.PdfInspector.Inspection;
import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.PdfProblemSplitter;
import com.mathworksheet.pdf.split.SectionRules;

/**
 * 책 등록(설계서 5장 A, 상태 전이). 단원 확인 대기 → 변환 중 → 구역 확인 대기 → 분석 중 → 유형 확인 대기 → 완료.
 * <ul>
 *   <li>올리기: 파일 저장(sha256), 글자 층 조사(쪽 번호·한글 비율), 단원 추천(파일마다 단원 하나, 파일 이름에서 이름)</li>
 *   <li>변환: 단원 쪽 전부 + 정답 쪽을 쪽마다 변환 원문(pdf_conversion)으로 저장. 있는 쪽은 다시 변환하지 않는다</li>
 *   <li>구역 찾기: 변환 결과로 문제를 미리 나눠 구역 이름·종류·문제 수·예시를 구역 표로 만든다(뽑기는 출판사 설정 → 기본 규칙)</li>
 * </ul>
 * 오래 걸리는 단계(변환·분석)는 {@link BookImportWorker}가 {@link #processNext()}로 하나씩 처리한다.
 */
@Service
public class BookImportService {

    private static final Logger log = LoggerFactory.getLogger(BookImportService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 파일 이름의 단원 번호 머리: "05_", "04_02_", "06 " */
    private static final Pattern FILE_UNIT = Pattern.compile("^[\\d_ .-]+");
    static final int MAX_ATTEMPTS = 3;

    public record Upload(String originalName, FileKind kind, Path file, Integer answerFrom, Integer answerTo) {
    }

    public record RegisterCommand(String title, BookKind kind, String publisher, int grade, Integer semester) {
    }

    private final BookRepository books;
    private final BookFileRepository files;
    private final BookPageRepository pages;
    private final UnitRepository units;
    private final UnitRangeRepository ranges;
    private final SectionRepository sections;
    private final PdfConversionRepository conversions;
    private final PublisherRepository publishers;
    private final BookImportRepository imports;
    private final PdfConverter converter;
    private final AppPaths paths;
    private final AppProperties properties;
    private final BookPages bookPages;
    private final BookAnalyzer analyzer;
    private final BookAiStep aiStep;
    private final ImportProgress progress;
    private final com.mathworksheet.problem.repository.ProblemRepository problems;
    private final com.mathworksheet.book.repository.SolvingTypeRepository types;
    private final com.mathworksheet.usage.CostLog costLog;
    private final com.mathworksheet.usage.MonthLimit monthLimit;

    public BookImportService(BookRepository books, BookFileRepository files, BookPageRepository pages, UnitRepository units,
                             UnitRangeRepository ranges, SectionRepository sections, PdfConversionRepository conversions,
                             PublisherRepository publishers, BookImportRepository imports, PdfConverter converter,
                             AppPaths paths, AppProperties properties, BookPages bookPages, BookAnalyzer analyzer,
                             BookAiStep aiStep, com.mathworksheet.problem.repository.ProblemRepository problems,
                             com.mathworksheet.book.repository.SolvingTypeRepository types, ImportProgress progress,
                             com.mathworksheet.usage.CostLog costLog, com.mathworksheet.usage.MonthLimit monthLimit) {
        this.costLog = costLog;
        this.monthLimit = monthLimit;
        this.books = books;
        this.files = files;
        this.pages = pages;
        this.units = units;
        this.ranges = ranges;
        this.sections = sections;
        this.conversions = conversions;
        this.publishers = publishers;
        this.imports = imports;
        this.converter = converter;
        this.paths = paths;
        this.properties = properties;
        this.bookPages = bookPages;
        this.analyzer = analyzer;
        this.aiStep = aiStep;
        this.progress = progress;
        this.problems = problems;
        this.types = types;
    }

    // ---------- 올리기 ----------

    /** @return 책 id */
    @Transactional
    public Long register(RegisterCommand cmd, List<Upload> uploads) {
        if (cmd.title() == null || cmd.title().isBlank()) {
            throw ApiException.badRequest("교재 이름을 넣어 주세요.");
        }
        if (uploads.isEmpty() || uploads.stream().noneMatch(u -> u.kind() != FileKind.ANSWER)) {
            throw ApiException.badRequest("문제 PDF를 하나 이상 올려 주세요.");
        }
        Publisher publisher = publisherFor(cmd.publisher());
        Book book = books.save(new Book(cmd.title().strip(), cmd.kind(), publisher.getId(), cmd.grade(),
                cmd.kind() == BookKind.WORKBOOK ? cmd.semester() : null, TextLayer.OK));
        boolean broken = false;
        int order = 0;
        List<BookFile> saved = new ArrayList<>();
        for (Upload u : uploads) {
            Inspection inspection = PdfInspector.inspect(u.file());
            // 스캔본: 글자 줄이 하나도 없다. 글자는 있는데 한글로 못 읽으면(NONE·BROKEN) 깨진 책으로 다룬다
            if (inspection.pages().stream().allMatch(p -> p.firstLine() == null || p.firstLine().isBlank())) {
                throw ApiException.badRequest("글자 층이 없는 PDF(스캔본)는 등록할 수 없습니다: " + u.originalName());
            }
            broken |= inspection.textLayer() != PdfInspector.TextLayer.OK && u.kind() != FileKind.ANSWER;
            Path target = store(book.getId(), inspection.sha256(), u.file());
            BookFile file = files.save(new BookFile(book.getId(), u.kind(), u.originalName(),
                    paths.books().relativize(target).toString().replace('\\', '/'), inspection.sha256(), ++order,
                    inspection.pageCount(), u.answerFrom(), u.answerTo()));
            for (PdfInspector.PageInfo p : inspection.pages()) {
                pages.save(new BookPage(file.getId(), p.page(), p.printed(),
                        p.printedSource() == null ? null : p.printedSource().name(), p.hangulRatio()));
            }
            saved.add(file);
        }
        if (broken) {
            book.setTextLayer(TextLayer.BROKEN);
        }
        recommendUnits(book, saved);
        imports.save(new BookImport(book.getId(), ImportState.UNIT_CHECK, broken
                ? "글자 층이 깨진 책입니다. 단원 이름을 확인해 주세요." : "단원 표를 확인해 주세요.", 0, 0, null));
        log.info("책 등록 시작: {} (파일 {}개)", book.getTitle(), saved.size());
        return book.getId();
    }

    private Publisher publisherFor(String name) {
        String n = name == null || name.isBlank() ? ReferenceDataLoader.DEFAULT_PUBLISHER : name.strip();
        return publishers.findByName(n).orElseGet(() -> {
            String base = publishers.findByName(ReferenceDataLoader.DEFAULT_PUBLISHER).map(Publisher::getSettings)
                    .orElse(ReferenceDataLoader.DEFAULT_SETTINGS);
            return publishers.save(new Publisher(n, base, false, null));
        });
    }

    private Path store(Long bookId, String sha256, Path source) {
        try {
            Path dir = paths.books().resolve(String.valueOf(bookId));
            Files.createDirectories(dir);
            Path target = dir.resolve(sha256.substring(0, 16) + ".pdf");
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException("PDF를 저장할 수 없습니다", e);
        }
    }

    /**
     * 단원 추천(첫 버전): 문제 파일마다 중단원 하나, 이름은 파일 이름에서 번호 머리를 뗀 것, 쪽 범위는 파일 전체
     * (정답이 같은 파일 뒤쪽에 있으면 그 앞까지). 정답 파일(또는 정답 쪽 범위)은 모든 단원의 정답 쪽 범위가 된다.
     * 책 전체 한 파일의 단원 나누기(꼬리말·목차)는 선생님이 단원 표에서 고친다.
     */
    private void recommendUnits(Book book, List<BookFile> saved) {
        List<UnitRange> answerRanges = new ArrayList<>();
        int order = 0;
        List<Unit> created = new ArrayList<>();
        for (BookFile f : saved) {
            if (f.getKind() == FileKind.ANSWER) {
                answerRanges.add(new UnitRange(null, f.getId(), RangeKind.ANSWER, 1, f.getPageCount()));
                continue;
            }
            int last = f.getPageCount();
            if (f.getKind() == FileKind.BOTH && f.getAnswerFrom() != null) {
                last = f.getAnswerFrom() - 1;
                answerRanges.add(new UnitRange(null, f.getId(), RangeKind.ANSWER, f.getAnswerFrom(),
                        f.getAnswerTo() == null ? f.getPageCount() : f.getAnswerTo()));
            }
            Unit unit = units.save(new Unit(book.getId(), null, UnitLevel.MID, unitName(f.getOriginalName()), ++order, null));
            ranges.save(new UnitRange(unit.getId(), f.getId(), RangeKind.PROBLEM, 1, Math.max(1, last)));
            created.add(unit);
        }
        for (Unit u : created) {
            for (UnitRange a : answerRanges) {
                ranges.save(new UnitRange(u.getId(), a.getBookFileId(), RangeKind.ANSWER, a.getFromPage(), a.getToPage()));
            }
        }
    }

    static String unitName(String fileName) {
        String base = fileName.replaceFirst("(?i)\\.pdf$", "");
        Matcher m = FILE_UNIT.matcher(base);
        String name = m.find() ? base.substring(m.end()) : base;
        return name.isBlank() ? base : name.strip();
    }

    // ---------- 확인 단계 ----------

    /** 단원 표 확인 → 변환 중 */
    @Transactional
    public void confirmUnits(Long bookId) {
        BookImport job = job(bookId);
        require(job, ImportState.UNIT_CHECK);
        if (units.findByBookIdOrderBySortOrderAsc(bookId).isEmpty()) {
            throw ApiException.badRequest("단원이 하나 이상 있어야 합니다.");
        }
        move(job, ImportState.CONVERT, "변환을 기다리는 중", 0);
    }

    /**
     * 구역 표 확인 → 분석 중. 고른 값은 출판사 설정(sectionChoices)에도 저장해 다음 책부터 미리 체크된다.
     *
     * @param included 구역 id → 뽑기 여부(없는 구역은 지금 값 그대로)
     */
    @Transactional
    public void confirmSections(Long bookId, Map<Long, Boolean> included) {
        BookImport job = job(bookId);
        require(job, ImportState.SECTION_CHECK);
        Book book = books.findById(bookId).orElseThrow();
        Publisher publisher = publishers.findById(book.getPublisherId()).orElseThrow();
        ObjectNode settings = settings(publisher);
        ObjectNode choices = settings.with("sectionChoices");
        for (Section s : sections.findByBookIdOrderByIdAsc(bookId)) {
            Boolean v = included.get(s.getId());
            if (v != null) {
                s.setIncluded(v);
                s.setKind(v ? (s.getKind() == SectionKind.ACTIVITY ? SectionKind.EXERCISE : s.getKind()) : SectionKind.ACTIVITY);
            }
            if (s.getKind() != SectionKind.LESSON) {
                choices.put(SectionRules.key(s.getName()), s.isIncluded());
            }
        }
        publisher.setSettings(settings.toString());
        publisher.setConfirmedAt(java.time.LocalDateTime.now());
        move(job, ImportState.ANALYZE, "분석을 기다리는 중", 0);
    }

    // ---------- 단원 표 고치기(단원 확인 대기에서만) ----------

    public record RangeEdit(Long bookFileId, RangeKind kind, int fromPage, int toPage) {
    }

    /** 단원 하나를 고친다: 이름, 쪽 범위(전부 바꿈), 표준 단원 연결(비우면 이름으로 다시 찾음) */
    @Transactional
    public void editUnit(Long bookId, Long unitId, String name, List<RangeEdit> newRanges, List<Long> standardUnitIds) {
        require(job(bookId), ImportState.UNIT_CHECK);
        Unit unit = units.findById(unitId).filter(u -> u.getBookId().equals(bookId))
                .orElseThrow(() -> ApiException.notFound("단원을 찾을 수 없습니다."));
        if (name != null && !name.isBlank()) {
            unit.setName(name.strip());
        }
        if (newRanges != null) {
            replaceRanges(bookId, unit, newRanges);
        }
        if (standardUnitIds != null) {
            unit.getStandardUnitIds().clear();
            unit.getStandardUnitIds().addAll(standardUnitIds);
        }
    }

    /** 단원 추가(책 전체 한 파일을 여러 단원으로 나눌 때) */
    @Transactional
    public Long addUnit(Long bookId, String name, List<RangeEdit> newRanges) {
        require(job(bookId), ImportState.UNIT_CHECK);
        int order = units.findByBookIdOrderBySortOrderAsc(bookId).stream().mapToInt(Unit::getSortOrder).max().orElse(0) + 1;
        Unit unit = units.save(new Unit(bookId, null, UnitLevel.MID, name == null || name.isBlank() ? "새 단원" : name.strip(), order, null));
        replaceRanges(bookId, unit, newRanges == null ? List.of() : newRanges);
        return unit.getId();
    }

    @Transactional
    public void deleteUnit(Long bookId, Long unitId) {
        require(job(bookId), ImportState.UNIT_CHECK);
        Unit unit = units.findById(unitId).filter(u -> u.getBookId().equals(bookId))
                .orElseThrow(() -> ApiException.notFound("단원을 찾을 수 없습니다."));
        ranges.deleteByUnitId(unit.getId());
        units.delete(unit);
    }

    private void replaceRanges(Long bookId, Unit unit, List<RangeEdit> newRanges) {
        for (RangeEdit r : newRanges) {
            BookFile f = files.findById(r.bookFileId()).filter(x -> x.getBookId().equals(bookId))
                    .orElseThrow(() -> ApiException.badRequest("이 책의 파일이 아닙니다."));
            if (r.fromPage() < 1 || r.toPage() < r.fromPage() || r.toPage() > f.getPageCount()) {
                throw ApiException.badRequest("쪽 범위가 맞지 않습니다: " + f.getOriginalName() + " " + r.fromPage() + "~" + r.toPage()
                        + "쪽(파일은 " + f.getPageCount() + "쪽)");
            }
        }
        ranges.deleteByUnitId(unit.getId());
        ranges.flush();
        for (RangeEdit r : newRanges) {
            ranges.save(new UnitRange(unit.getId(), r.bookFileId(), r.kind(), r.fromPage(), r.toPage()));
        }
    }

    /** 단원 확인 전에 보여 줄 예상 변환: 아직 변환하지 않은 쪽 수와 비용(쪽당 $0.005, 14장) */
    @Transactional(readOnly = true)
    public int pagesToConvert(Long bookId) {
        int n = 0;
        Map<Long, SortedSet<Integer>> needed = new LinkedHashMap<>();
        for (Unit u : units.findByBookIdOrderBySortOrderAsc(bookId)) {
            for (UnitRange r : ranges.findByUnitIdOrderByIdAsc(u.getId())) {
                SortedSet<Integer> set = needed.computeIfAbsent(r.getBookFileId(), k -> new TreeSet<>());
                for (int p = r.getFromPage(); p <= r.getToPage(); p++) {
                    set.add(p);
                }
            }
        }
        for (Map.Entry<Long, SortedSet<Integer>> e : needed.entrySet()) {
            SortedSet<Integer> missing = new TreeSet<>(e.getValue());
            conversions.findByBookFileIdOrderByFilePageAsc(e.getKey()).forEach(c -> missing.remove(c.getFilePage()));
            n += missing.size();
        }
        return n;
    }

    // ---------- 유형 확인(유형 확인 대기) ----------

    /**
     * 대표 유형 확인 → 완료. 고친 유형(이름·대표 여부)을 저장하고, 이 책 문제가 쓰는 유형을 모두 "선생님 확인"으로 둔다.
     *
     * @param edits 유형 id → (새 이름, 대표 여부). 없는 유형은 그대로
     */
    @Transactional
    public void confirmTypes(Long bookId, Map<Long, TypeEdit> edits) {
        BookImport job = job(bookId);
        require(job, ImportState.TYPE_CHECK);
        Set<Long> used = new java.util.HashSet<>();
        problems.findByBookIdAndOriginProblemIdIsNull(bookId).forEach(p -> {
            if (p.getTypeId() != null) {
                used.add(p.getTypeId());
            }
        });
        for (Map.Entry<Long, TypeEdit> e : edits.entrySet()) {
            SolvingType t = types.findById(e.getKey()).orElseThrow(() -> ApiException.notFound("유형을 찾을 수 없습니다."));
            if (e.getValue().name() != null && !e.getValue().name().isBlank()) {
                t.setName(e.getValue().name().strip());
            }
            if (e.getValue().representative() != null) {
                t.setRepresentative(e.getValue().representative());
            }
            used.add(t.getId());
        }
        types.findAllById(used).forEach(t -> t.setConfirmed(true));
        move(job, ImportState.DONE, "등록 완료", 100);
    }

    public record TypeEdit(String name, Boolean representative) {
    }

    // ---------- 작업 실행 ----------

    /** 변환·분석 단계가 남은 작업 하나를 처리한다. @return 처리했으면 true */
    @Transactional(noRollbackFor = RuntimeException.class)
    public boolean processNext() {
        BookImport job = imports.findFirstByStateInOrderByIdAsc(List.of(ImportState.CONVERT, ImportState.ANALYZE)).orElse(null);
        if (job == null) {
            return false;
        }
        try {
            if (job.getState() == ImportState.CONVERT) {
                convert(job);
                findSections(job);
                move(job, ImportState.SECTION_CHECK, "구역 표를 확인해 주세요.", 100);
            } else {
                analyze(job);
            }
            job.setError(null);
        } catch (RuntimeException e) {
            job.setAttempts(job.getAttempts() + 1);
            job.setError(e.getMessage());
            log.warn("책 등록 작업 {} 실패({}회): {}", job.getId(), job.getAttempts(), e.getMessage());
            if (job.getAttempts() >= MAX_ATTEMPTS) {
                job.setDetail(job.getState() + " 단계에서 멈춤");
                job.setState(ImportState.FAILED);
            }
        }
        return true;
    }

    /** 실패한 작업을 처음 실패한 단계부터 다시(설계서 5장: 실패 → 다시 시도) */
    @Transactional
    public void retry(Long bookId) {
        BookImport job = job(bookId);
        require(job, ImportState.FAILED);
        ImportState back = job.getDetail() != null && job.getDetail().startsWith(ImportState.ANALYZE.name())
                ? ImportState.ANALYZE : ImportState.CONVERT;
        job.setAttempts(0);
        move(job, back, "다시 시도하는 중", 0);
    }

    /** 다시 분석을 막는 이유(없으면 빈 목록) */
    public record ReanalyzeBlock(long inWorksheets, long touched, long variants) {

        public boolean blocked() {
            return inWorksheets > 0 || touched > 0 || variants > 0;
        }

        public String message() {
            List<String> why = new ArrayList<>();
            if (inWorksheets > 0) {
                why.add("문제지에 담긴 문제 " + inWorksheets + "개");
            }
            if (touched > 0) {
                why.add("선생님이 고치거나 확인한 문제 " + touched + "개");
            }
            if (variants > 0) {
                why.add("이 책 문제로 만든 변형 " + variants + "개");
            }
            return "다시 분석하면 이 책의 문제를 지우고 새로 만듭니다. " + String.join(", ", why)
                    + "가 있어 선생님 작업이 사라지므로 다시 분석할 수 없습니다.";
        }
    }

    /** 이 책의 원본 문제 중 다시 분석으로 사라지면 안 되는 것 */
    @Transactional(readOnly = true)
    public ReanalyzeBlock reanalyzeBlock(Long bookId) {
        List<com.mathworksheet.problem.domain.Problem> originals = problems.findByBookIdAndOriginProblemIdIsNull(bookId);
        List<Long> ids = originals.stream().map(com.mathworksheet.problem.domain.Problem::getId).toList();
        if (ids.isEmpty()) {
            return new ReanalyzeBlock(0, 0, 0);
        }
        long touched = originals.stream().filter(p -> p.getTeacherTouchedAt() != null).count();
        return new ReanalyzeBlock(problems.countInWorksheets(ids), touched, problems.countByOriginProblemIdIn(ids));
    }

    /**
     * 이미 등록한 책 다시 분석(6-2): 저장된 변환 결과(Mathpix 0원)로 문제 나누기·정답·그림·AI를 처음부터 다시 하고 유형 확인으로 간다.
     * AI는 같은 요청이면 저장본을 다시 쓴다. 문제지에 담긴 문제, 선생님이 손댄 문제, 변형이 있으면 막는다(11-08 사용자 결정).
     */
    @Transactional
    public void reanalyze(Long bookId) {
        BookImport job = job(bookId);
        if (job.getState() != ImportState.DONE && job.getState() != ImportState.TYPE_CHECK && job.getState() != ImportState.FAILED) {
            throw ApiException.badRequest("등록이 끝난 책만 다시 분석할 수 있습니다(지금: " + job.getState() + ").");
        }
        ReanalyzeBlock block = reanalyzeBlock(bookId);
        if (block.blocked()) {
            throw ApiException.badRequest(block.message());
        }
        job.setAttempts(0);
        move(job, ImportState.ANALYZE, "다시 분석을 기다리는 중", 0);
    }

    /** 단원 쪽 전부 + 정답 쪽을 쪽마다 저장. 이미 있는 쪽은 건너뛴다(앱을 껐다 켜도 이어 감) */
    void convert(BookImport job) {
        Map<Long, SortedSet<Integer>> needed = new LinkedHashMap<>();
        for (Unit u : units.findByBookIdOrderBySortOrderAsc(job.getBookId())) {
            for (UnitRange r : ranges.findByUnitIdOrderByIdAsc(u.getId())) {
                SortedSet<Integer> set = needed.computeIfAbsent(r.getBookFileId(), k -> new TreeSet<>());
                for (int p = r.getFromPage(); p <= r.getToPage(); p++) {
                    set.add(p);
                }
            }
        }
        int total = needed.values().stream().mapToInt(SortedSet::size).sum();
        int done = 0;
        for (Map.Entry<Long, SortedSet<Integer>> e : needed.entrySet()) {
            BookFile file = files.findById(e.getKey()).orElseThrow();
            SortedSet<Integer> missing = new TreeSet<>(e.getValue());
            conversions.findByBookFileIdOrderByFilePageAsc(file.getId()).forEach(c -> missing.remove(c.getFilePage()));
            done += e.getValue().size() - missing.size();
            if (missing.isEmpty()) {
                continue;
            }
            if (missing.size() > properties.pdf().maxNewPages()) {
                throw new IllegalStateException("한 번에 변환할 수 있는 쪽 수(" + properties.pdf().maxNewPages() + "쪽)를 넘습니다: "
                        + missing.size() + "쪽");
            }
            job.setDetail("변환 중: " + file.getOriginalName() + " " + missing.size() + "쪽");
            if (converter.billed()) {
                monthLimit.check();
            }
            PdfConverter.Result result = converter.convert(bookPages.pdf(file), missing);
            if (converter.billed()) {
                costLog.mathpix(result.requested());
            }
            for (int p : missing) {
                String page = result.pages().get(p);
                if (page == null) {
                    throw new IllegalStateException("변환 결과에 " + p + "쪽이 없습니다: " + file.getOriginalName());
                }
                conversions.save(new PdfConversion(file.getId(), p, null, page));
            }
            done += missing.size();
            job.setProgress(total == 0 ? 100 : done * 100 / total);
        }
    }

    /** 변환 결과로 문제를 미리 나눠 구역 표를 만든다. 뽑기 기본값은 출판사 설정 → 기본 규칙 */
    void findSections(BookImport job) {
        Book book = books.findById(job.getBookId()).orElseThrow();
        SectionRules rules = rules(book);
        sections.deleteByBookId(book.getId());
        Map<String, Section> byName = new LinkedHashMap<>();
        for (Unit u : units.findByBookIdOrderBySortOrderAsc(book.getId())) {
            PdfProblemSplitter.Result split = split(u, rules);
            // 빼는 구역(활동·O/X 등)은 선생님이 뽑기로 바꿀 수 있게 행으로 둔다. 소단원 제목(LESSON)은 행으로 만들지 않는다
            for (PdfProblemSplitter.Section s : split.sections()) {
                if (s.kind() == SectionRules.Kind.ACTIVITY) {
                    byName.computeIfAbsent(SectionRules.key(s.name()), k -> sections.save(new Section(book.getId(), u.getId(),
                            s.name(), SectionKind.ACTIVITY, false, null, null, 0, null)));
                }
            }
            // 문제가 나온 구역: 나뉜 문제의 구역 이름으로 행을 만들고 문제 수·예시를 센다(본문 "문제 N"도 한 행)
            for (ExtractedProblem p : split.problems()) {
                String name = p.section() == null || p.section().isBlank() ? "본문 문제" : p.section();
                Section row = byName.computeIfAbsent(SectionRules.key(name), k -> {
                    SectionKind kind = SectionKind.valueOf(rules.kind(name).name());
                    return sections.save(new Section(book.getId(), u.getId(), name, kind, kind != SectionKind.ACTIVITY, null, null,
                            0, null));
                });
                row.setProblemCount(row.getProblemCount() + 1);
                if (row.getExample() == null) {
                    row.setExample(Previews.cut(p.body(), 120));
                }
            }
        }
    }

    /** 단원의 문제 쪽을 나눈다(변환 원문 + 글자 층) */
    PdfProblemSplitter.Result split(Unit unit, SectionRules rules) {
        List<PdfProblemSplitter.PageInput> inputs = new ArrayList<>();
        for (UnitRange r : ranges.findByUnitIdOrderByIdAsc(unit.getId())) {
            if (r.getKind() != RangeKind.PROBLEM) {
                continue;
            }
            inputs.addAll(bookPages.load(files.findById(r.getBookFileId()).orElseThrow(), r.getFromPage(), r.getToPage()).inputs());
        }
        return new PdfProblemSplitter(rules).split(inputs);
    }

    /** 분석: 문제 나누기·정답 짝짓기·그림·문제 저장 → AI 처리(분류·요약·정답 인용·원본 독립 풀이) → 유형 확인 대기 */
    void analyze(BookImport job) {
        Book book = books.findById(job.getBookId()).orElseThrow();
        job.setDetail("문제를 나누는 중");
        progress.update(book.getId(), "문제를 나누고 그림을 저장하는 중", 0, 1);
        List<BookAnalyzer.Analyzed> analyzed = analyzer.analyze(book, rules(book));
        job.setDetail("AI가 분류·요약하는 중");
        BookAiStep.Outcome ai;
        try {
            ai = aiStep.process(book, analyzed);
        } finally {
            progress.clear(book.getId());
        }
        analyzed.forEach(BookAnalyzer::applyChecks);
        long check = analyzed.stream().filter(a -> !a.problem().qualityReasonList().isEmpty()).count();
        String aiNote = !ai.ran() ? " AI 키가 없어 분류·요약을 하지 않았습니다."
                : ai.stoppedBy() != null ? " AI 비용 상한에서 멈췄습니다." : String.format(" AI 비용 $%.2f.", ai.dollars());
        move(job, ImportState.TYPE_CHECK, "문제 " + analyzed.size() + "개(확인 필요 " + check + "개)." + aiNote + " 대표 유형을 확인해 주세요.", 100);
    }

    SectionRules rules(Book book) {
        Publisher publisher = publishers.findById(book.getPublisherId()).orElseThrow();
        Map<String, Boolean> choices = new LinkedHashMap<>();
        settings(publisher).path("sectionChoices").fields().forEachRemaining(e -> choices.put(e.getKey(), e.getValue().asBoolean()));
        return new SectionRules(choices);
    }

    private static ObjectNode settings(Publisher p) {
        try {
            JsonNode n = JSON.readTree(p.getSettings());
            return n instanceof ObjectNode o ? o : JSON.createObjectNode();
        } catch (IOException e) {
            return JSON.createObjectNode();
        }
    }


    BookImport job(Long bookId) {
        return imports.findByBookId(bookId).orElseThrow(() -> ApiException.notFound("책 등록 작업을 찾을 수 없습니다."));
    }

    private static void require(BookImport job, ImportState state) {
        if (job.getState() != state) {
            throw ApiException.badRequest("지금 단계에서는 할 수 없습니다(현재: " + job.getState() + ").");
        }
    }

    private static void move(BookImport job, ImportState to, String detail, int progress) {
        job.setState(to);
        job.setDetail(detail);
        job.setProgress(progress);
    }
}
