package com.mathworksheet.ocr.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * OCR 원문. <b>읽기 전용</b>이다(CLAUDE.md 절대 원칙 1). 변경 메서드를 두지 않고 {@code @Immutable}로 갱신 SQL도 막는다.
 */
@Entity
@Immutable
@Table(name = "ocr_result")
public class OcrResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_image_id")
    private SourceImage image;

    @Column(nullable = false, length = 30)
    private String engine;

    /** 엔진이 돌려준 JSON 전체 */
    @Lob
    @Column(name = "raw_json", nullable = false)
    private String rawJson;

    @Lob
    private String text;

    @Lob
    @Column(name = "line_data")
    private String lineData;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected OcrResult() {
    }

    public OcrResult(SourceImage image, String engine, String rawJson, String text, String lineData) {
        this.image = image;
        this.engine = engine;
        this.rawJson = rawJson;
        this.text = text;
        this.lineData = lineData;
    }

    public Long getId() {
        return id;
    }

    public SourceImage getImage() {
        return image;
    }

    public String getEngine() {
        return engine;
    }

    public String getRawJson() {
        return rawJson;
    }

    public String getText() {
        return text;
    }

    public String getLineData() {
        return lineData;
    }
}
