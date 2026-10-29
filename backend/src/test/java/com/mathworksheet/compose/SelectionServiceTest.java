package com.mathworksheet.compose;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.TextLayer;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.compose.ComposeDtos.Mode;
import com.mathworksheet.compose.ComposeDtos.SelectRequest;
import com.mathworksheet.compose.ComposeDtos.SelectResult;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.repository.ProblemRepository;

/**
 * 범위: 기준 교과서 "평면도형" 단원(표준 중단원 평면도형의 성질) → 그 교과서 문제가 분류된 소단원(다각형·원과 부채꼴) → 문제집의 같은 소단원 문제.
 * 문제집의 입체도형(다른 중단원) 문제는 빠진다.
 */
@SpringBootTest
@Transactional
class SelectionServiceTest {

    @Autowired
    SelectionService selection;

    @Autowired
    BookRepository books;

    @Autowired
    UnitRepository units;

    @Autowired
    StandardUnitRepository standardUnits;

    @Autowired
    SolvingTypeRepository types;

    @Autowired
    ProblemRepository problems;

    @Autowired
    com.mathworksheet.book.repository.PublisherRepository publishers;

    Long publisher;
    Book textbook;
    Book workbook;
    Unit plane;
    Unit solid;
    Unit workPlane;
    StandardUnit polygon;
    StandardUnit circle;
    StandardUnit polyhedron;
    final List<Long> textbookPlane = new ArrayList<>();
    Long workPolygon;
    Long workSolid;
    Long workUnclassified;
    Long simple;
    Long excluded;

    @BeforeEach
    void setUp() {
        publisher = publishers.findByName("기본 설정").orElseThrow().getId();
        List<StandardUnit> std = standardUnits.findByGradeOrderBySortOrderAsc(1);
        StandardUnit planeMid = find(std, "평면도형의 성질");
        StandardUnit solidMid = find(std, "입체도형의 성질");
        polygon = find(std, "다각형");
        circle = find(std, "원과 부채꼴");
        polyhedron = find(std, "다면체");

        textbook = books.save(new Book("교과서", BookKind.TEXTBOOK, publisher, 1, null, TextLayer.OK));
        workbook = books.save(new Book("문제집", BookKind.WORKBOOK, publisher, 1, null, TextLayer.OK));
        plane = unit(textbook, "평면도형", planeMid);
        solid = unit(textbook, "입체도형", solidMid);
        workPlane = unit(workbook, "평면도형의 성질", planeMid);
        Unit workSolidUnit = unit(workbook, "입체도형의 성질", solidMid);

        SolvingType rep = types.save(new SolvingType(polygon.getId(), "대각선의 개수", null, true, true));
        for (int i = 0; i < 3; i++) {
            textbookPlane.add(problem(textbook, plane, polygon, i == 0 ? rep : null, "중").getId());
        }
        textbookPlane.add(problem(textbook, plane, circle, null, "하").getId());
        textbookPlane.add(problem(textbook, plane, circle, null, "상").getId());
        problem(textbook, solid, polyhedron, null, "중");

        workPolygon = problem(workbook, workPlane, polygon, null, "중").getId();
        workSolid = problem(workbook, workSolidUnit, polyhedron, null, "중").getId();
        workUnclassified = problem(workbook, workPlane, null, null, null).getId();
        Problem s = problem(workbook, workPlane, polygon, null, "하");
        s.markSimple(true, "RULE");
        simple = s.getId();
        Problem e = problem(workbook, workPlane, polygon, null, "하");
        e.exclude();
        excluded = e.getId();
        problems.flush();
    }

    @Test
    void 기준_교과서의_단원을_표준_단원으로_바꿔_다른_교재에서도_같은_범위의_문제만_가져온다() {
        SelectResult r = selection.select(new SelectRequest(Mode.AUTO, textbook.getId(), List.of(plane.getId()),
                List.of(textbook.getId(), workbook.getId()), 50, null, null, null, 1L));
        assertThat(r.problemIds()).containsExactlyInAnyOrderElementsOf(concat(textbookPlane, workPolygon, workUnclassified));
        assertThat(r.problemIds()).doesNotContain(workSolid, simple, excluded);
        assertThat(r.simpleIds()).containsExactly(simple);
        assertThat(r.candidates()).isEqualTo(7);
        assertThat(r.warnings()).anyMatch(w -> w.contains("후보가 7문제뿐"));
    }

    @Test
    void 기준_교과서를_빼고_문제집에서만_낼_수_있다() {
        SelectResult r = selection.select(new SelectRequest(Mode.AUTO, textbook.getId(), List.of(plane.getId()),
                List.of(workbook.getId()), 2, null, null, null, 1L));
        assertThat(r.problemIds()).containsExactlyInAnyOrder(workPolygon, workUnclassified);
    }

    @Test
    void 단원_전체는_고른_단원의_문제를_단순_문제와_제외만_빼고_모두_넣는다() {
        SelectResult r = selection.select(new SelectRequest(Mode.UNIT_ALL, null, List.of(workPlane.getId()),
                List.of(workbook.getId()), null, null, null, null, null));
        assertThat(r.problemIds()).containsExactlyInAnyOrder(workPolygon, workUnclassified);
    }

    @Test
    void 형식_조건에_맞는_문제만() {
        SelectResult r = selection.select(new SelectRequest(Mode.UNIT_ALL, null, List.of(plane.getId()),
                List.of(textbook.getId()), null, List.of(ProblemType.CHOICE), null, null, null));
        assertThat(r.problemIds()).isEmpty();
        assertThat(r.warnings()).anyMatch(w -> w.contains("넣을 문제가 없습니다"));
    }

    @Test
    void 교재나_범위가_없거나_학년이_섞이면_만들_수_없다() {
        assertThatThrownBy(() -> selection.select(new SelectRequest(Mode.AUTO, textbook.getId(), List.of(plane.getId()),
                List.of(), 10, null, null, null, 1L))).isInstanceOf(ApiException.class).hasMessageContaining("교재");
        Book grade2 = books.save(new Book("중2 문제집", BookKind.WORKBOOK, publisher, 2, null, TextLayer.OK));
        assertThatThrownBy(() -> selection.select(new SelectRequest(Mode.AUTO, textbook.getId(), List.of(plane.getId()),
                List.of(grade2.getId()), 10, null, null, null, 1L))).isInstanceOf(ApiException.class).hasMessageContaining("한 학년");
    }

    @Test
    void 바꾸기는_같은_범위에서_시험지에_없는_문제로() {
        SelectRequest scope = new SelectRequest(Mode.AUTO, textbook.getId(), List.of(plane.getId()),
                List.of(textbook.getId(), workbook.getId()), 3, null, null, null, 1L);
        ProblemPicker.Swapped s = selection.swap(new ComposeDtos.SwapRequest(scope, textbookPlane.get(1), List.of(textbookPlane.get(2))));
        // 같은 소단원(다각형)·난이도(중)·형식: 교과서 0번 또는 문제집 다각형
        assertThat(s.id()).isIn(textbookPlane.get(0), workPolygon);
        assertThat(s.note()).isNull();
    }

    private Unit unit(Book book, String name, StandardUnit mid) {
        Unit u = new Unit(book.getId(), null, UnitLevel.BIG, name, 0, null);
        u.getStandardUnitIds().add(mid.getId());
        return units.save(u);
    }

    private Problem problem(Book book, Unit unit, StandardUnit small, SolvingType type, String level) {
        Problem p = new Problem(ProblemType.SHORT, "문제 " + unit.getName(), book.getTitle(), "중1", 1, "1");
        p.placeInBook(book.getId(), unit.getId(), null);
        p.classify(small == null ? null : small.getId(), type == null ? null : type.getId());
        if (level != null) {
            p.setDifficulty(level, "AI");
        }
        p.enterAnswer("3");
        return problems.save(p);
    }

    private static StandardUnit find(List<StandardUnit> list, String name) {
        return list.stream().filter(s -> s.getName().equals(name)).findFirst().orElseThrow();
    }

    private static List<Long> concat(List<Long> a, Long... more) {
        List<Long> out = new ArrayList<>(a);
        out.addAll(List.of(more));
        return out;
    }

    @SuppressWarnings("unused")
    private static Map<String, Integer> none() {
        return null;
    }
}
