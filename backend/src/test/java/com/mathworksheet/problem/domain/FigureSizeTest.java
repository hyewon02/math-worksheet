package com.mathworksheet.problem.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.mathworksheet.common.ApiException;

class FigureSizeTest {

    @Test
    void 비율로_바꿔도_원래_인쇄_크기로_되돌릴_수_있다() {
        Problem p = new Problem(ProblemType.SHORT, "[그림:a]", "교과서", "중1", 1, "1");
        p.addFigure("a", "a.png", 30, 3.5);
        Figure f = p.getFigures().getFirst();

        f.resize(80);
        assertThat(f.getWidthCm()).isNull();
        assertThat(f.getDisplayWidth()).isEqualTo(80);

        f.restoreOriginalSize();
        assertThat(f.getWidthCm()).isEqualTo(3.5);
    }

    @Test
    void 처음_크기를_모르는_그림은_원본_크기로_되돌릴_수_없다() {
        Problem p = new Problem(ProblemType.SHORT, "[그림:b]", "교과서", "중1", 1, "1");
        p.addFigure("b", "b.png", 50);
        Figure f = p.getFigures().getFirst();

        assertThatThrownBy(f::restoreOriginalSize).isInstanceOf(ApiException.class);
    }
}
