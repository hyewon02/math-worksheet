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

/** 구역 표의 한 줄(이름·종류·뽑기 여부·문제 수·예시) */
@Entity
@Table(name = "section")
public class Section {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "unit_id")
    private Long unitId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 10)
    private SectionKind kind;

    @Column(name = "included", nullable = false)
    private boolean included;

    @Column(name = "printed_from")
    private Integer printedFrom;

    @Column(name = "printed_to")
    private Integer printedTo;

    @Column(name = "problem_count", nullable = false)
    private int problemCount;

    @Column(name = "example", length = 300)
    private String example;

    protected Section() {
    }

    public Section(Long bookId, Long unitId, String name, SectionKind kind, boolean included, Integer printedFrom, Integer printedTo, int problemCount, String example) {
        this.bookId = bookId;
        this.unitId = unitId;
        this.name = name;
        this.kind = kind;
        this.included = included;
        this.printedFrom = printedFrom;
        this.printedTo = printedTo;
        this.problemCount = problemCount;
        this.example = example;
    }

    public Long getId() {
        return id;
    }

    public Long getBookId() {
        return bookId;
    }

    public Long getUnitId() {
        return unitId;
    }

    public void setUnitId(Long unitId) {
        this.unitId = unitId;
    }

    public String getName() {
        return name;
    }

    public SectionKind getKind() {
        return kind;
    }

    public void setKind(SectionKind kind) {
        this.kind = kind;
    }

    public boolean isIncluded() {
        return included;
    }

    public void setIncluded(boolean included) {
        this.included = included;
    }

    public Integer getPrintedFrom() {
        return printedFrom;
    }

    public void setPrintedFrom(Integer printedFrom) {
        this.printedFrom = printedFrom;
    }

    public Integer getPrintedTo() {
        return printedTo;
    }

    public void setPrintedTo(Integer printedTo) {
        this.printedTo = printedTo;
    }

    public int getProblemCount() {
        return problemCount;
    }

    public void setProblemCount(int problemCount) {
        this.problemCount = problemCount;
    }

    public String getExample() {
        return example;
    }

    public void setExample(String example) {
        this.example = example;
    }
}
