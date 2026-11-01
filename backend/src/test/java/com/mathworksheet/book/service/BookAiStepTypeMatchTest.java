package com.mathworksheet.book.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.book.domain.SolvingType;

/** AI가 유형 이름을 조금 바꿔 쓰면 가까운 기존 유형으로(샘플 등록에서 비슷한 유형이 20개 넘게 생긴 문제) */
class BookAiStepTypeMatchTest {

    final List<SolvingType> existing = List.of(
            new SolvingType(1L, "다각형의 내각의 크기의 합", null, true, true),
            new SolvingType(1L, "정다각형의 한 내각과 한 외각의 크기", null, true, true),
            new SolvingType(1L, "삼각형의 내각과 외각을 이용한 각의 크기", null, true, true));

    @Test
    void 이름을_덧붙이거나_조금_바꾼_유형은_기존_유형으로_본다() {
        // 실제 샘플 등록에서 새로 생겼던 이름들
        assertThat(BookAiStep.closest(existing, "다각형의 내각의 크기의 합, 정다각형의 한 내각의 크기")).map(SolvingType::getName)
                .contains("다각형의 내각의 크기의 합");
        assertThat(BookAiStep.closest(existing, "정다각형의 한 내각의 크기와 한 외각의 크기")).map(SolvingType::getName)
                .contains("정다각형의 한 내각과 한 외각의 크기");
    }

    @Test
    void 다른_유형은_새로_만든다() {
        assertThat(BookAiStep.closest(existing, "다각형의 대각선의 개수")).isEmpty();
        assertThat(BookAiStep.closest(existing, "원의 원주와 넓이 구하기")).isEmpty();
        // 짧은 이름 하나가 다른 이름에 들어 있어도 같은 유형으로 보지 않는다
        assertThat(BookAiStep.closest(List.of(new SolvingType(1L, "각", null, false, false)), "삼각형의 넓이")).isEmpty();
    }
}
