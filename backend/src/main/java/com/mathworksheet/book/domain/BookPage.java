package com.mathworksheet.book.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 쪽: 인쇄 쪽 번호와 그 출처(레이블/꼬리말/Mathpix/추정), 글자 층 한글 비율 */
@Entity
@Table(name = "book_page")
public class BookPage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_file_id", nullable = false)
    private Long bookFileId;

    @Column(name = "file_page", nullable = false)
    private int filePage;

    @Column(name = "printed_page")
    private Integer printedPage;

    @Column(name = "printed_source", length = 15)
    private String printedSource;

    @Column(name = "hangul_ratio")
    private Double hangulRatio;

    protected BookPage() {
    }

    public BookPage(Long bookFileId, int filePage, Integer printedPage, String printedSource, Double hangulRatio) {
        this.bookFileId = bookFileId;
        this.filePage = filePage;
        this.printedPage = printedPage;
        this.printedSource = printedSource;
        this.hangulRatio = hangulRatio;
    }

    public Long getId() {
        return id;
    }

    public Long getBookFileId() {
        return bookFileId;
    }

    public int getFilePage() {
        return filePage;
    }

    public Integer getPrintedPage() {
        return printedPage;
    }

    public void setPrintedPage(Integer printedPage) {
        this.printedPage = printedPage;
    }

    public String getPrintedSource() {
        return printedSource;
    }

    public void setPrintedSource(String printedSource) {
        this.printedSource = printedSource;
    }

    public Double getHangulRatio() {
        return hangulRatio;
    }
}
