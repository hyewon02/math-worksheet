package com.mathworksheet.book.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/** PDF 변환 원문(쪽마다, Mathpix lines.json). 읽기 전용: 고치는 메서드를 두지 않는다(CLAUDE.md 절대 원칙 1) */
@Entity
@Table(name = "pdf_conversion")
public class PdfConversion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_file_id", nullable = false)
    private Long bookFileId;

    @Column(name = "file_page", nullable = false)
    private int filePage;

    @Column(name = "mathpix_pdf_id", length = 100)
    private String mathpixPdfId;

    @Lob
    @Column(name = "lines_json", nullable = false)
    private String linesJson;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected PdfConversion() {
    }

    public PdfConversion(Long bookFileId, int filePage, String mathpixPdfId, String linesJson) {
        this.bookFileId = bookFileId;
        this.filePage = filePage;
        this.mathpixPdfId = mathpixPdfId;
        this.linesJson = linesJson;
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

    public String getMathpixPdfId() {
        return mathpixPdfId;
    }

    public String getLinesJson() {
        return linesJson;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
