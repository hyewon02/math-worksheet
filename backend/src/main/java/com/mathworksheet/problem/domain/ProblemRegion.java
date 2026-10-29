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
 * 문제가 차지하는 원본 PDF 영역(설계서 6장): 책 파일 + 파일 안 쪽 + Mathpix 좌표(px, 왼쪽 위 기준).
 * 쪽·단을 넘는 문제는 여러 개다. 원본 보기·출처 표시에 쓴다.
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

    @Column(name = "book_file_id")
    private Long bookFileId;

    @Column(name = "file_page")
    private Integer filePage;

    @Column(name = "printed_page")
    private Integer printedPage;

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

    ProblemRegion(Problem problem, Long bookFileId, Integer filePage, Integer printedPage, int x, int y, int width,
                  int height, int sortOrder) {
        this.problem = problem;
        this.bookFileId = bookFileId;
        this.filePage = filePage;
        this.printedPage = printedPage;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.sortOrder = sortOrder;
    }

    public Long getBookFileId() {
        return bookFileId;
    }

    public Integer getFilePage() {
        return filePage;
    }

    public Integer getPrintedPage() {
        return printedPage;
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
