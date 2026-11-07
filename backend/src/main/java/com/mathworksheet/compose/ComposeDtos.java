package com.mathworksheet.compose;

import java.util.List;
import java.util.Map;

import com.mathworksheet.problem.domain.ProblemType;

import jakarta.validation.constraints.NotNull;

/** 시험지 만들기 문제 고르기 API의 요청·응답 */
public final class ComposeDtos {

    private ComposeDtos() {
    }

    /** 만들기 방식. 유형 변형 연습지는 5단계(변형)에서 */
    public enum Mode {
        AUTO, UNIT_ALL
    }

    /**
     * @param baseBookId 기준 교과서(자동 선택). 시험 범위를 정하는 책
     * @param unitIds    자동 선택: 기준 교과서의 단원. 단원 전체: 고른 교재들의 단원
     * @param bookIds    문제를 가져올 교재(1권 이상)
     * @param count      문항 수(자동 선택, 기본 20, 1~50)
     * @param types      문제 형식 조건(없으면 모두)
     * @param difficulty 하·중·상 개수(선택)
     * @param bookCounts 책별 문항 수(선택)
     * @param seed       같은 값이면 같은 결과(테스트·다시 뽑기용). 없으면 매번 다르게
     */
    public record SelectRequest(@NotNull(message = "만들기 방식이 필요합니다.") Mode mode, Long baseBookId, List<Long> unitIds,
                                List<Long> bookIds, Integer count, List<ProblemType> types, Map<String, Integer> difficulty,
                                Map<Long, Integer> bookCounts, Long seed) {
    }

    /**
     * @param problemIds 시험지 순서대로
     * @param candidates 조건에 맞는 후보 수
     * @param simpleIds  범위 안에서 단순 문제라 뺀 문제(미리보기의 "뺀 문제 보기")
     */
    public record SelectResult(List<Long> problemIds, int candidates, List<String> warnings, List<Long> simpleIds) {
    }

    /**
     * 유형 변형 연습지의 대표 문제 한 줄.
     *
     * @param alternatives 같은 유형의 다른 문제("다른 문제 보기")
     * @param hasFigure    그림이 있음(그림 속 숫자를 바꿔야 하는데 맞는 그림 틀이 없으면 변형하지 못할 수 있음)
     * @param check        대표 문제가 확인 필요(정상 문제가 없음)
     */
    public record Representative(Long typeId, String typeName, String standardUnit, boolean representativeType,
                                 Long problemId, List<Long> alternatives, int problems, boolean hasFigure, boolean check) {
    }

    /** 변형 만들기 요청: 원본마다 개수. exclude는 지금 시험지에 있는 문제 */
    public record VariantRequest(List<com.mathworksheet.variant.VariantJobs.Item> items, List<Long> exclude) {
    }

    /** @param problemIds 미리보기에 있는 문제(할 일이 남은 원본만 처리) */
    public record AiCheckRequest(List<Long> problemIds) {
    }

    /** @param inSheet 지금 시험지에 있는 문제 */
    public record SwapRequest(@NotNull SelectRequest scope, @NotNull Long problemId, List<Long> inSheet) {
    }
}
