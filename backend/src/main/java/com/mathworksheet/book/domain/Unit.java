package com.mathworksheet.book.domain;

import java.util.LinkedHashSet;
import java.util.Set;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/** 책의 단원(대·중·소). 쪽 범위·표준 단원 연결은 UnitRange·unit_standard_unit */
@Entity
@Table(name = "unit")
public class Unit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "parent_id")
    private Long parentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "level", nullable = false, length = 10)
    private UnitLevel level;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "semester")
    private Integer semester;

    /** 연결된 표준 단원(여러 개 가능, 설계서 6장) */
    @ElementCollection
    @CollectionTable(name = "unit_standard_unit", joinColumns = @JoinColumn(name = "unit_id"))
    @Column(name = "standard_unit_id")
    private Set<Long> standardUnitIds = new LinkedHashSet<>();

    protected Unit() {
    }

    public Unit(Long bookId, Long parentId, UnitLevel level, String name, int sortOrder, Integer semester) {
        this.bookId = bookId;
        this.parentId = parentId;
        this.level = level;
        this.name = name;
        this.sortOrder = sortOrder;
        this.semester = semester;
    }

    public Long getId() {
        return id;
    }

    public Long getBookId() {
        return bookId;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public UnitLevel getLevel() {
        return level;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public Integer getSemester() {
        return semester;
    }

    public void setSemester(Integer semester) {
        this.semester = semester;
    }

    public Set<Long> getStandardUnitIds() {
        return standardUnitIds;
    }
}
