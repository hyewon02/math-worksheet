package com.mathworksheet.book.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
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

/** 책 PDF 파일. 같은 파일은 sha256으로 알아본다 */
@Entity
@Table(name = "book_file")
public class BookFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 10)
    private FileKind kind;

    @Column(name = "original_name", nullable = false, length = 300)
    private String originalName;

    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "answer_from")
    private Integer answerFrom;

    @Column(name = "answer_to")
    private Integer answerTo;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected BookFile() {
    }

    public BookFile(Long bookId, FileKind kind, String originalName, String filePath, String sha256, int sortOrder, int pageCount, Integer answerFrom, Integer answerTo) {
        this.bookId = bookId;
        this.kind = kind;
        this.originalName = originalName;
        this.filePath = filePath;
        this.sha256 = sha256;
        this.sortOrder = sortOrder;
        this.pageCount = pageCount;
        this.answerFrom = answerFrom;
        this.answerTo = answerTo;
    }

    public Long getId() {
        return id;
    }

    public Long getBookId() {
        return bookId;
    }

    public FileKind getKind() {
        return kind;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getSha256() {
        return sha256;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public int getPageCount() {
        return pageCount;
    }

    public Integer getAnswerFrom() {
        return answerFrom;
    }

    public void setAnswerFrom(Integer answerFrom) {
        this.answerFrom = answerFrom;
    }

    public Integer getAnswerTo() {
        return answerTo;
    }

    public void setAnswerTo(Integer answerTo) {
        this.answerTo = answerTo;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
