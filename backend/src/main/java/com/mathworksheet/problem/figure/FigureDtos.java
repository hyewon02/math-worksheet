package com.mathworksheet.problem.figure;

import jakarta.validation.constraints.NotNull;

public final class FigureDtos {

    private FigureDtos() {
    }

    /** @param version 그림이 바뀌어 올라간 문제 version */
    public record FigureResult(String marker, String url, int displayWidth, boolean groupStem, Long version) {
    }

    /** @param original true면 원래 인쇄 크기로 되돌린다(displayWidth는 무시) */
    public record FigureChange(@NotNull(message = "version이 필요합니다.") Long version, Integer displayWidth, Boolean original) {
    }
}
