package com.mathworksheet.compose;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.mathworksheet.compose.ProblemPicker.Candidate;
import com.mathworksheet.compose.ProblemPicker.Options;
import com.mathworksheet.compose.ProblemPicker.Picked;
import com.mathworksheet.problem.domain.ProblemType;

class ProblemPickerTest {

    /** id, 책, 소단원(=순서), 유형, 대표 여부, 난이도, 형식, 확인 필요, 묶음 */
    static Candidate c(long id, long book, long unit, Long type, boolean rep, String level, ProblemType kind, boolean check, Long group) {
        return new Candidate(id, book, unit, (int) unit, type, rep, level, kind, check, group, (int) id);
    }

    static Candidate c(long id, long unit, Long type, boolean rep, String level) {
        return c(id, 1, unit, type, rep, level, ProblemType.SHORT, false, null);
    }

    static Map<Long, Candidate> byId(List<Candidate> pool) {
        return pool.stream().collect(Collectors.toMap(Candidate::id, Function.identity()));
    }

    @Test
    void 대표_유형마다_한_문제씩_먼저_뽑고_남은_자리를_채운다() {
        List<Candidate> pool = new ArrayList<>();
        // 유형 10(대표) 1문제, 유형 20(대표) 1문제, 대표가 아닌 유형 30 문제 많음
        pool.add(c(1, 1, 10L, true, "중"));
        pool.add(c(2, 2, 20L, true, "중"));
        for (long i = 3; i <= 20; i++) {
            pool.add(c(i, 1, 30L, false, "중"));
        }
        for (long seed = 0; seed < 20; seed++) {
            Picked p = ProblemPicker.pick(pool, new Options(4, null, null, true), seed);
            assertThat(p.ids()).hasSize(4).contains(1L, 2L);
            assertThat(p.warnings()).isEmpty();
        }
    }

    @Test
    void 대표_유형이_문항_수보다_많으면_알린다() {
        List<Candidate> pool = List.of(c(1, 1, 10L, true, "중"), c(2, 1, 11L, true, "중"), c(3, 1, 12L, true, "중"));
        Picked p = ProblemPicker.pick(pool, new Options(2, null, null, true), 1);
        assertThat(p.ids()).hasSize(2);
        assertThat(p.warnings()).anyMatch(w -> w.contains("대표 유형이 3개"));
    }

    @Test
    void 확인_필요_문제는_정상_문제가_모자랄_때만_들어간다() {
        List<Candidate> pool = new ArrayList<>();
        for (long i = 1; i <= 5; i++) {
            pool.add(c(i, 1, 1, null, false, "중", ProblemType.SHORT, false, null));
        }
        for (long i = 6; i <= 10; i++) {
            pool.add(c(i, 1, 1, null, false, "중", ProblemType.SHORT, true, null));
        }
        for (long seed = 0; seed < 20; seed++) {
            assertThat(ProblemPicker.pick(pool, new Options(5, null, null, true), seed).ids()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L);
            assertThat(ProblemPicker.pick(pool, new Options(7, null, null, true), seed).ids()).contains(1L, 2L, 3L, 4L, 5L).hasSize(7);
        }
    }

    @Test
    void 난이도_개수를_맞추고_모자라면_인접_난이도로_채우고_알린다() {
        List<Candidate> pool = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            pool.add(c(i, 1, null, false, i <= 6 ? "하" : "중"));
        }
        pool.add(c(11, 1, null, false, "상"));
        Map<Long, Candidate> all = byId(pool);
        Picked p = ProblemPicker.pick(pool, new Options(6, Map.of("하", 2, "중", 2, "상", 2), null, true), 3);
        Map<String, Long> levels = p.ids().stream().collect(Collectors.groupingBy(id -> all.get(id).level(), Collectors.counting()));
        assertThat(levels).containsEntry("하", 2L).containsEntry("상", 1L).containsEntry("중", 3L);
        assertThat(p.warnings()).anyMatch(w -> w.contains("난이도 상 문제가 모자라 중"));
    }

    @Test
    void 후보가_모자라면_있는_만큼_넣고_알린다() {
        Picked p = ProblemPicker.pick(List.of(c(1, 1, null, false, "중"), c(2, 1, null, false, "하")), new Options(5, null, null, true), 0);
        assertThat(p.ids()).hasSize(2);
        assertThat(p.warnings()).anyMatch(w -> w.contains("후보가 2문제뿐"));
    }

    @Test
    void 책별_문항_수를_맞춘다() {
        List<Candidate> pool = new ArrayList<>();
        for (long i = 1; i <= 10; i++) {
            pool.add(c(i, i <= 5 ? 100 : 200, 1, null, false, "중", ProblemType.SHORT, false, null));
        }
        Map<Long, Candidate> all = byId(pool);
        for (long seed = 0; seed < 10; seed++) {
            Picked p = ProblemPicker.pick(pool, new Options(4, null, Map.of(100L, 1, 200L, 3), true), seed);
            assertThat(p.ids().stream().filter(id -> all.get(id).bookId() == 100)).hasSize(1);
        }
    }

    @Test
    void 공통_지문_묶음은_함께_뽑고_모두_센다_자리가_모자라면_뺀다() {
        List<Candidate> pool = List.of(
                c(1, 1, 1, null, false, "중", ProblemType.SHORT, false, 7L),
                c(2, 1, 1, null, false, "중", ProblemType.SHORT, false, 7L),
                c(3, 1, 1, null, false, "중", ProblemType.SHORT, false, 7L),
                c(4, 1, 1, null, false, "중", ProblemType.SHORT, false, null));
        for (long seed = 0; seed < 10; seed++) {
            List<Long> four = ProblemPicker.pick(pool, new Options(4, null, null, true), seed).ids();
            assertThat(four).containsExactly(1L, 2L, 3L, 4L);
            assertThat(ProblemPicker.pick(pool, new Options(2, null, null, true), seed).ids()).containsExactly(4L);
        }
    }

    @Test
    void 순서는_표준_단원_순_같은_단원은_하_중_상_서술형은_맨_끝() {
        List<Candidate> pool = List.of(
                c(1, 1, 2, null, false, "하", ProblemType.SHORT, false, null),
                c(2, 1, 1, null, false, "상", ProblemType.SHORT, false, null),
                c(3, 1, 1, null, false, "하", ProblemType.CHOICE, false, null),
                c(4, 1, 1, null, false, "하", ProblemType.ESSAY, false, null),
                c(5, 1, 1, null, false, null, ProblemType.SHORT, false, null));
        assertThat(ProblemPicker.all(pool)).containsExactly(3L, 5L, 2L, 1L, 4L);
    }

    @Test
    void 같은_seed면_같은_결과() {
        List<Candidate> pool = new ArrayList<>();
        for (long i = 1; i <= 30; i++) {
            pool.add(c(i, i % 3, null, false, "중"));
        }
        assertThat(ProblemPicker.pick(pool, new Options(10, null, null, true), 42).ids())
                .isEqualTo(ProblemPicker.pick(pool, new Options(10, null, null, true), 42).ids());
    }

    @Test
    void 바꾸기는_같은_조건부터_찾고_없으면_조건을_풀고_알린다() {
        Candidate now = c(1, 1, 10L, false, "중");
        List<Candidate> pool = List.of(now, c(2, 1, 10L, false, "중"), c(3, 1, 10L, false, "상"), c(4, 2, 99L, false, "중"));
        ProblemPicker.Swapped same = ProblemPicker.swap(pool, now, List.of(1L), 0);
        assertThat(same.id()).isEqualTo(2L);
        assertThat(same.note()).isNull();

        ProblemPicker.Swapped relaxed = ProblemPicker.swap(pool, now, List.of(1L, 2L), 0);
        assertThat(relaxed.id()).isEqualTo(3L);
        assertThat(relaxed.note()).contains("난이도가 다른");

        assertThat(ProblemPicker.swap(pool, now, List.of(1L, 2L, 3L), 0).note()).contains("단원이 다른");
        assertThat(ProblemPicker.swap(pool, now, List.of(1L, 2L, 3L, 4L), 0).id()).isNull();
    }
}
