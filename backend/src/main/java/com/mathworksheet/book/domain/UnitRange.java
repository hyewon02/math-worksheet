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

/** 단원의 쪽 범위(파일 안 쪽). 본문과 부록처럼 여러 개일 수 있다 */
@Entity
@Table(name = "unit_range")
public class UnitRange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "unit_id", nullable = false)
    private Long unitId;

    @Column(name = "book_file_id", nullable = false)
    private Long bookFileId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 10)
    private RangeKind kind;

    @Column(name = "from_page", nullable = false)
    private int fromPage;

    @Column(name = "to_page", nullable = false)
    private int toPage;

    protected UnitRange() {
    }

    public UnitRange(Long unitId, Long bookFileId, RangeKind kind, int fromPage, int toPage) {
        this.unitId = unitId;
        this.bookFileId = bookFileId;
        this.kind = kind;
        this.fromPage = fromPage;
        this.toPage = toPage;
    }

    public Long getId() {
        return id;
    }

    public Long getUnitId() {
        return unitId;
    }

    public Long getBookFileId() {
        return bookFileId;
    }

    public RangeKind getKind() {
        return kind;
    }

    public int getFromPage() {
        return fromPage;
    }

    public void setFromPage(int fromPage) {
        this.fromPage = fromPage;
    }

    public int getToPage() {
        return toPage;
    }

    public void setToPage(int toPage) {
        this.toPage = toPage;
    }
}
