package com.mathworksheet.book.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 표준 단원(대·중·소단원). 개발자가 교육과정 기준으로 미리 넣는다 */
@Entity
@Table(name = "standard_unit")
public class StandardUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_id")
    private Long parentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "level", nullable = false, length = 10)
    private UnitLevel level;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "semester")
    private Integer semester;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    protected StandardUnit() {
    }

    public StandardUnit(Long parentId, UnitLevel level, int grade, Integer semester, int sortOrder, String name) {
        this.parentId = parentId;
        this.level = level;
        this.grade = grade;
        this.semester = semester;
        this.sortOrder = sortOrder;
        this.name = name;
    }

    /** 표준 단원 목록이 바뀌면 순서만 맞춘다(시작할 때 ReferenceDataLoader) */
    public void moveTo(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public Long getId() {
        return id;
    }

    public Long getParentId() {
        return parentId;
    }

    public UnitLevel getLevel() {
        return level;
    }

    public int getGrade() {
        return grade;
    }

    public Integer getSemester() {
        return semester;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public String getName() {
        return name;
    }
}
