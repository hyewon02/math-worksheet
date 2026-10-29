package com.mathworksheet.book.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/** 정답지 원문: 구역 머리 아래 번호별 답(설계서 5장 A-6). 읽기 전용 */
@Entity
@Table(name = "answer_source")
public class AnswerSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "book_file_id", nullable = false)
    private Long bookFileId;

    @Column(name = "head_raw", nullable = false, length = 300)
    private String headRaw;

    @Column(name = "head_name", length = 200)
    private String headName;

    @Column(name = "page_from", nullable = false)
    private int pageFrom;

    @Column(name = "page_to", nullable = false)
    private int pageTo;

    @Column(name = "explicit", nullable = false)
    private boolean explicit;

    @Column(name = "series", nullable = false)
    private int series;

    @Column(name = "number", nullable = false)
    private int number;

    @Column(name = "label", length = 30)
    private String label;

    @Column(name = "labeled", nullable = false)
    private boolean labeled;

    @Lob
    @Column(name = "text")
    private String text;

    @Column(name = "quick", nullable = false)
    private boolean quick;

    @Lob
    @Column(name = "rubric")
    private String rubric;

    @Column(name = "answer_page", nullable = false)
    private int answerPage;

    @Lob
    @Column(name = "issues")
    private String issues;

    protected AnswerSource() {
    }

    public AnswerSource(Long bookId, Long bookFileId, String headRaw, String headName, int pageFrom, int pageTo, boolean explicit, int series, int number, String label, boolean labeled, String text, boolean quick, String rubric, int answerPage, String issues) {
        this.bookId = bookId;
        this.bookFileId = bookFileId;
        this.headRaw = headRaw;
        this.headName = headName;
        this.pageFrom = pageFrom;
        this.pageTo = pageTo;
        this.explicit = explicit;
        this.series = series;
        this.number = number;
        this.label = label;
        this.labeled = labeled;
        this.text = text;
        this.quick = quick;
        this.rubric = rubric;
        this.answerPage = answerPage;
        this.issues = issues;
    }

    public Long getId() {
        return id;
    }

    public Long getBookId() {
        return bookId;
    }

    public Long getBookFileId() {
        return bookFileId;
    }

    public String getHeadRaw() {
        return headRaw;
    }

    public String getHeadName() {
        return headName;
    }

    public int getPageFrom() {
        return pageFrom;
    }

    public int getPageTo() {
        return pageTo;
    }

    public boolean isExplicit() {
        return explicit;
    }

    public int getSeries() {
        return series;
    }

    public int getNumber() {
        return number;
    }

    public String getLabel() {
        return label;
    }

    public boolean isLabeled() {
        return labeled;
    }

    public String getText() {
        return text;
    }

    public boolean isQuick() {
        return quick;
    }

    public String getRubric() {
        return rubric;
    }

    public int getAnswerPage() {
        return answerPage;
    }

    public String getIssues() {
        return issues;
    }
}
