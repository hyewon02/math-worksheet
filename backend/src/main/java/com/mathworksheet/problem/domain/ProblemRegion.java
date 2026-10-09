package com.mathworksheet.problem.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 문제가 차지하는 사진 영역(사진 픽셀, 왼쪽 위 기준). 2단 쪽이나 두 장에 걸친 문제는 여러 개다.
 * 검수 화면에서 원본 사진의 이 영역을 강조한다.
 */
@Entity
@Table(name = "problem_region")
public class ProblemRegion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "problem_id")
    private Problem problem;

    @Column(name = "source_image_id", nullable = false)
    private Long sourceImageId;

    @Column(nullable = false)
    private int x;

    @Column(nullable = false)
    private int y;

    @Column(nullable = false)
    private int width;

    @Column(nullable = false)
    private int height;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ProblemRegion() {
    }

    ProblemRegion(Problem problem, Long sourceImageId, int x, int y, int width, int height, int sortOrder) {
        this.problem = problem;
        this.sourceImageId = sourceImageId;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.sortOrder = sortOrder;
    }

    public Long getSourceImageId() {
        return sourceImageId;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
