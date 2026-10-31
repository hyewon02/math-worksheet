package com.mathworksheet.problem;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.TextLayer;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.repository.ProblemRepository;

/** 문제은행 거르기(설계서 7장): 책·단원·유형·난이도, 변형 문제는 기본으로 숨김 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProblemBankFilterTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    BookRepository books;

    @Autowired
    PublisherRepository publishers;

    @Autowired
    UnitRepository units;

    @Autowired
    StandardUnitRepository standardUnits;

    @Autowired
    SolvingTypeRepository types;

    @Autowired
    ProblemRepository problems;

    Book book;
    Unit first;
    Unit second;
    SolvingType type;
    Problem origin;

    @BeforeEach
    void setUp() {
        Long publisher = publishers.findByName("기본 설정").orElseThrow().getId();
        book = books.save(new Book("거르기 책", BookKind.WORKBOOK, publisher, 1, null, TextLayer.OK));
        Book other = books.save(new Book("다른 책", BookKind.WORKBOOK, publisher, 1, null, TextLayer.OK));
        first = units.save(new Unit(book.getId(), null, UnitLevel.BIG, "1단원", 0, null));
        second = units.save(new Unit(book.getId(), null, UnitLevel.BIG, "2단원", 1, null));
        StandardUnit small = standardUnits.findByGradeOrderBySortOrderAsc(1).stream()
                .filter(s -> s.getLevel() == UnitLevel.SMALL).findFirst().orElseThrow();
        type = types.save(new SolvingType(small.getId(), "거르기 유형", null, true, true));

        origin = save(book, first, type, "하");
        save(book, first, null, "상");
        save(book, second, type, "중");
        save(other, null, null, "하");
        Problem variant = problems.save(origin.variant(origin.getBodyMarkdown(), java.util.List.of()));
        variant.placeInBook(book.getId(), first.getId(), null);
        problems.flush();
    }

    private Problem save(Book b, Unit u, SolvingType t, String level) {
        Problem p = new Problem(ProblemType.SHORT, "거르기 문제 " + level, b.getTitle(), "중1", 1, "1");
        p.placeInBook(b.getId(), u == null ? null : u.getId(), null);
        p.classify(t == null ? null : t.getStandardUnitId(), t == null ? null : t.getId());
        p.setDifficulty(level, "AI");
        return problems.save(p);
    }

    @Test
    void 책_단원_유형_난이도로_거르고_책을_고르면_책_순서로_보인다() throws Exception {
        mvc.perform(get("/api/problems").param("bookId", book.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(origin.getId()));
        mvc.perform(get("/api/problems").param("bookId", book.getId().toString()).param("unitId", first.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/problems").param("typeId", type.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/problems").param("bookId", book.getId().toString()).param("difficulty", "상"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].difficulty").value("상"));
    }

    @Test
    void 변형_문제는_기본으로_숨기고_고르면_보인다() throws Exception {
        mvc.perform(get("/api/problems").param("bookId", book.getId().toString()).param("variants", "true"))
                .andExpect(jsonPath("$.totalElements").value(4));
    }
}
