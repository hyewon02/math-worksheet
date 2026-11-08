package com.mathworksheet.book.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.ImportState;
import com.mathworksheet.book.domain.TextLayer;
import com.mathworksheet.book.repository.BookImportRepository;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.worksheet.domain.SpaceSize;
import com.mathworksheet.worksheet.domain.Worksheet;
import com.mathworksheet.worksheet.repository.TemplateRepository;
import com.mathworksheet.worksheet.repository.WorksheetRepository;
import com.mathworksheet.worksheet.service.SnapshotFactory;

/** 이미 등록한 책 다시 분석(6-2): 선생님 작업이 있으면 막고, 없으면 분석 단계로 돌린다. 분석 자체는 등록 흐름 테스트가 본다 */
@SpringBootTest
@Transactional
class BookReanalyzeTest {

    @Autowired
    BookImportService service;

    @Autowired
    BookRepository books;

    @Autowired
    BookImportRepository imports;

    @Autowired
    PublisherRepository publishers;

    @Autowired
    ProblemRepository problems;

    @Autowired
    WorksheetRepository worksheets;

    @Autowired
    TemplateRepository templates;

    @Autowired
    SnapshotFactory snapshots;

    Long bookId;
    Problem problem;

    @BeforeEach
    void setUp() {
        Long publisher = publishers.findByName("기본 설정").orElseThrow().getId();
        bookId = books.save(new Book("다시 분석 책", BookKind.TEXTBOOK, publisher, 1, null, TextLayer.OK)).getId();
        imports.save(new BookImport(bookId, ImportState.DONE, "등록 완료", 100, 0, null));
        problem = new Problem(ProblemType.SHORT, "3에 2를 더하시오.", "다시 분석 책", "중1", 10, "1");
        problem.placeInBook(bookId, null, null);
        problem = problems.saveAndFlush(problem);
    }

    @Test
    void 선생님_작업이_없으면_분석_단계로_돌린다() {
        service.reanalyze(bookId);

        assertThat(imports.findByBookId(bookId).orElseThrow().getState()).isEqualTo(ImportState.ANALYZE);
    }

    @Test
    void 선생님이_고치거나_확인한_문제가_있으면_막는다() {
        problem.markTeacherTouched();
        problems.flush();

        assertThatThrownBy(() -> service.reanalyze(bookId)).isInstanceOf(ApiException.class)
                .hasMessageContaining("선생님이 고치거나 확인한 문제 1개");
        assertThat(imports.findByBookId(bookId).orElseThrow().getState()).isEqualTo(ImportState.DONE);
    }

    @Test
    void 문제지에_담긴_문제나_변형이_있으면_막는다() {
        Worksheet w = new Worksheet("WS-9999", "시험", LocalDate.now(), templates.findAll().getFirst());
        w.add(snapshots.of(problem), SpaceSize.NORMAL);
        worksheets.saveAndFlush(w);
        problems.saveAndFlush(problem.aiVariant("4에 2를 더하시오.", List.of()));

        BookImportService.ReanalyzeBlock block = service.reanalyzeBlock(bookId);

        assertThat(block.inWorksheets()).isEqualTo(1);
        assertThat(block.variants()).isEqualTo(1);
        assertThatThrownBy(() -> service.reanalyze(bookId)).hasMessageContaining("문제지에 담긴 문제 1개")
                .hasMessageContaining("변형 1개");
    }

    @Test
    void 등록_중인_책은_다시_분석하지_않는다() {
        BookImport job = imports.findByBookId(bookId).orElseThrow();
        job.setState(ImportState.SECTION_CHECK);
        imports.flush();

        assertThatThrownBy(() -> service.reanalyze(bookId)).hasMessageContaining("등록이 끝난 책만");
    }
}
