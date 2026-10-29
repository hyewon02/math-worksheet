package com.mathworksheet.book.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.book.repository.BookImportRepository;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.SectionRepository;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.repository.UnitRangeRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.repository.ProblemRepository;

/** 책 목록·상세 화면에 보낼 내용(읽기 전용) */
@Service
@Transactional(readOnly = true)
public class BookQueryService {

    /** 쪽당 Mathpix 단가(14장, 10-27 청구 화면 확인) */
    public static final double MATHPIX_PER_PAGE = 0.005;

    public record BookRow(Long id, String title, String kind, String publisher, int grade, Integer semester, String textLayer,
                          String state, String detail, int progress, int problems, int checkCount, LocalDateTime createdAt) {
    }

    public record FileView(Long id, String kind, String originalName, int pageCount, Integer answerFrom, Integer answerTo) {
    }

    public record RangeView(Long bookFileId, String kind, int fromPage, int toPage, Integer printedFrom, Integer printedTo) {
    }

    public record UnitView(Long id, String name, int sortOrder, List<RangeView> ranges, List<Long> standardUnitIds) {
    }

    public record SectionView(Long id, String name, String kind, boolean included, int problemCount, String example) {
    }

    public record TypeView(Long id, Long standardUnitId, String standardUnit, String name, String description, boolean representative,
                           boolean confirmed, int problems) {
    }

    public record CheckItem(Long problemId, Integer page, String number, String preview, List<String> reasons) {
    }

    public record BookDetail(BookRow book, String error, List<FileView> files, List<UnitView> units, int pagesToConvert,
                             double estimatedDollars, List<SectionView> sections, List<TypeView> types, List<CheckItem> checks) {
    }

    public record StandardUnitView(Long id, Long parentId, String level, String name) {
    }

    private final BookRepository books;
    private final BookFileRepository files;
    private final UnitRepository units;
    private final UnitRangeRepository ranges;
    private final SectionRepository sections;
    private final SolvingTypeRepository types;
    private final StandardUnitRepository standardUnits;
    private final PublisherRepository publishers;
    private final BookImportRepository imports;
    private final ProblemRepository problems;
    private final BookImportService importService;
    private final com.mathworksheet.book.repository.BookPageRepository pages;
    private final ImportProgress progress;

    public BookQueryService(BookRepository books, BookFileRepository files, UnitRepository units, UnitRangeRepository ranges,
                            SectionRepository sections, SolvingTypeRepository types, StandardUnitRepository standardUnits,
                            PublisherRepository publishers, BookImportRepository imports, ProblemRepository problems,
                            BookImportService importService, com.mathworksheet.book.repository.BookPageRepository pages,
                            ImportProgress progress) {
        this.books = books;
        this.files = files;
        this.units = units;
        this.ranges = ranges;
        this.sections = sections;
        this.types = types;
        this.standardUnits = standardUnits;
        this.publishers = publishers;
        this.imports = imports;
        this.problems = problems;
        this.importService = importService;
        this.pages = pages;
        this.progress = progress;
    }

    public List<BookRow> list() {
        return books.findAll().stream().sorted((a, b) -> Long.compare(b.getId(), a.getId())).map(this::row).toList();
    }

    public BookDetail detail(Long bookId) {
        Book book = books.findById(bookId).orElseThrow(() -> ApiException.notFound("책을 찾을 수 없습니다."));
        BookImport job = imports.findByBookId(bookId).orElse(null);
        List<FileView> fileViews = files.findByBookIdOrderBySortOrderAsc(bookId).stream()
                .map(f -> new FileView(f.getId(), f.getKind().name(), f.getOriginalName(), f.getPageCount(), f.getAnswerFrom(),
                        f.getAnswerTo())).toList();
        List<UnitView> unitViews = units.findByBookIdOrderBySortOrderAsc(bookId).stream().map(u -> new UnitView(u.getId(),
                u.getName(), u.getSortOrder(), ranges.findByUnitIdOrderByIdAsc(u.getId()).stream().map(r -> new RangeView(
                        r.getBookFileId(), r.getKind().name(), r.getFromPage(), r.getToPage(), printed(r.getBookFileId(), r.getFromPage()),
                        printed(r.getBookFileId(), r.getToPage()))).toList(), List.copyOf(u.getStandardUnitIds()))).toList();
        int toConvert = importService.pagesToConvert(bookId);
        List<SectionView> sectionViews = sections.findByBookIdOrderByIdAsc(bookId).stream().map(s -> new SectionView(s.getId(),
                s.getName(), s.getKind().name(), s.isIncluded(), s.getProblemCount(), s.getExample())).toList();
        List<Problem> list = problems.findByBookIdAndOriginProblemIdIsNull(bookId);
        return new BookDetail(row(book), job == null ? null : job.getError(), fileViews, unitViews, toConvert,
                Math.round(toConvert * MATHPIX_PER_PAGE * 100) / 100.0, sectionViews, typeViews(list), checks(list));
    }

    /** 이 책 문제가 쓰는 유형 + 그 소단원의 다른 대표 유형 */
    private List<TypeView> typeViews(List<Problem> list) {
        Set<Long> smalls = new LinkedHashSet<>();
        list.forEach(p -> {
            if (p.getStandardUnitId() != null) {
                smalls.add(p.getStandardUnitId());
            }
        });
        List<TypeView> out = new ArrayList<>();
        for (SolvingType t : types.findByStandardUnitIdIn(smalls)) {
            int n = (int) list.stream().filter(p -> t.getId().equals(p.getTypeId())).count();
            String unit = standardUnits.findById(t.getStandardUnitId()).map(StandardUnit::getName).orElse("");
            out.add(new TypeView(t.getId(), t.getStandardUnitId(), unit, t.getName(), t.getDescription(), t.isRepresentative(),
                    t.isConfirmed(), n));
        }
        return out;
    }

    private static List<CheckItem> checks(List<Problem> list) {
        return list.stream().filter(p -> p.getQualityStatus() == QualityStatus.CHECK).map(p -> new CheckItem(p.getId(), p.getPage(),
                p.getOriginalNumber(), preview(p.getBodyMarkdown()), p.qualityReasonList())).toList();
    }

    public List<StandardUnitView> standardUnits(int grade) {
        return standardUnits.findByGradeOrderBySortOrderAsc(grade).stream().filter(s -> s.getLevel() != UnitLevel.BIG)
                .map(s -> new StandardUnitView(s.getId(), s.getParentId(), s.getLevel().name(), s.getName())).toList();
    }

    private BookRow row(Book b) {
        BookImport job = imports.findByBookId(b.getId()).orElse(null);
        List<Problem> list = problems.findByBookIdAndOriginProblemIdIsNull(b.getId());
        String publisher = publishers.findById(b.getPublisherId()).map(p -> p.getName()).orElse("");
        // 분석 중이면 메모리의 진행 상황(한 트랜잭션이라 DB에는 끝날 때 보임)
        var now = progress.get(b.getId());
        String detail = now.map(ImportProgress.Now::detail).orElse(job == null ? null : job.getDetail());
        int percent = now.map(ImportProgress.Now::percent).orElse(job == null ? 0 : job.getProgress());
        return new BookRow(b.getId(), b.getTitle(), b.getKind().name(), publisher, b.getGrade(), b.getSemester(), b.getTextLayer().name(),
                job == null ? null : job.getState().name(), detail, percent,
                list.size(), (int) list.stream().filter(p -> p.getQualityStatus() == QualityStatus.CHECK).count(), b.getCreatedAt());
    }

    private Integer printed(Long fileId, int filePage) {
        // 인쇄 쪽 번호가 없는 쪽(도입·빈 쪽)은 null
        return pages.findByBookFileIdOrderByFilePageAsc(fileId).stream().filter(p -> p.getFilePage() == filePage)
                .findFirst().map(com.mathworksheet.book.domain.BookPage::getPrintedPage).orElse(null);
    }

    private static String preview(String body) {
        return Previews.cut(body, 80);
    }

    /** 테스트·화면용: 책 파일 */
    public List<BookFile> filesOf(Long bookId) {
        return files.findByBookIdOrderBySortOrderAsc(bookId);
    }

    /** 단원 이름 목록(테스트용) */
    public List<String> unitNames(Long bookId) {
        return units.findByBookIdOrderBySortOrderAsc(bookId).stream().map(Unit::getName).toList();
    }
}
