package com.mathworksheet.ocr.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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
 * 등록한 사진 1장. 파일은 이미지 저장소(originals/)에 사본으로 두고 DB에는 상대 경로만 둔다.
 * SHA-256으로 같은 사진을 다시 등록·OCR하지 않는다(설계서 5장 1단계).
 */
@Entity
@Table(name = "source_image")
public class SourceImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "upload_batch_id")
    private UploadBatch batch;

    /** 이미지 저장소 기준 상대 경로. 저장 전에는 빈 값 */
    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 64, unique = true)
    private String sha256;

    @Column(name = "original_name", nullable = false, length = 500)
    private String originalName;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** Mathpix 좌표의 기준 크기. OCR 뒤에 채운다 */
    private Integer width;

    private Integer height;

    @Column(nullable = false)
    private boolean downscaled;

    @Column(name = "split_confirmed", nullable = false)
    private boolean splitConfirmed;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected SourceImage() {
    }

    public SourceImage(UploadBatch batch, String sha256, String originalName, int sortOrder) {
        this.batch = batch;
        this.sha256 = sha256;
        this.originalName = originalName;
        this.sortOrder = sortOrder;
        this.filePath = "";
    }

    public void storedAt(String relativePath) {
        this.filePath = relativePath;
    }

    public void measured(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** 원본을 긴 변 2000px로 줄여 보관함(설계서 5장 6단계). 좌표(width·height)는 처음 사진 기준 그대로 둔다 */
    public void markDownscaled() {
        this.downscaled = true;
    }

    public boolean isDownscaled() {
        return downscaled;
    }

    public void confirmSplit() {
        this.splitConfirmed = true;
    }

    public Long getId() {
        return id;
    }

    public UploadBatch getBatch() {
        return batch;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getSha256() {
        return sha256;
    }

    public String getOriginalName() {
        return originalName;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Integer getWidth() {
        return width;
    }

    public Integer getHeight() {
        return height;
    }

    public boolean isSplitConfirmed() {
        return splitConfirmed;
    }
}
