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

/** 공통 지문이 차지하는 사진 영역. 검수 화면에서 하위 문제를 볼 때 함께 강조한다 */
@Entity
@Table(name = "problem_group_region")
public class ProblemGroupRegion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ProblemGroup group;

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

    protected ProblemGroupRegion() {
    }

    ProblemGroupRegion(ProblemGroup group, Long sourceImageId, int x, int y, int width, int height, int sortOrder) {
        this.group = group;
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
}
