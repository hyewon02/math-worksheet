package com.mathworksheet.review;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 그림 손질 내용(설계서 9장). 처음 그림에 이 순서로 적용한다: 회전 → 흑백 정리 → 지우개.
 *
 * @param cleanup 흑백 정리: 회색 배경을 하얗게, 선을 진하게(폰 사진에서 기본)
 * @param rotate  회전 각도(도, 시계 방향이 +). 기울기 보정은 몇 도, 90도 단위도 된다
 * @param erase   지우개 자국. 좌표는 회전·흑백 정리 후 크기를 맞춘 그림(화면 미리보기)의 픽셀
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FigureRecipe(boolean cleanup, double rotate, List<Stroke> erase) {

    public FigureRecipe {
        erase = erase == null ? List.of() : List.copyOf(erase);
    }

    /**
     * @param width  붓 굵기(픽셀)
     * @param points [[x, y], …]
     */
    public record Stroke(int width, List<List<Integer>> points) {

        public Stroke {
            points = points == null ? List.of() : List.copyOf(points);
        }
    }

    public static final FigureRecipe NONE = new FigureRecipe(false, 0, List.of());

    @JsonIgnore
    public boolean isEmpty() {
        return !cleanup && rotate % 360 == 0 && erase.isEmpty();
    }
}
