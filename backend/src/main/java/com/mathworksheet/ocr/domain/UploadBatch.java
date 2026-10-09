package com.mathworksheet.ocr.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 사진 등록 한 번(설계서 5장 1단계). 교재명·학년은 이 묶음에서 나온 문제에 모두 들어간다.
 */
@Entity
@Table(name = "upload_batch")
public class UploadBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String textbook;

    @Column(nullable = false, length = 10)
    private String grade;

    /** 등록한 폴더 이름(화면 표시용) */
    @Column(name = "folder_name", length = 500)
    private String folderName;

    /** OCR 시작을 눌렀는지. 월 한도 확인에서 취소하면 false로 남는다 */
    @Column(name = "ocr_requested", nullable = false)
    private boolean ocrRequested;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected UploadBatch() {
    }

    public UploadBatch(String textbook, String grade, String folderName) {
        this.textbook = textbook;
        this.grade = grade;
        this.folderName = folderName;
    }

    public void markOcrRequested() {
        this.ocrRequested = true;
    }

    public Long getId() {
        return id;
    }

    public String getTextbook() {
        return textbook;
    }

    public String getGrade() {
        return grade;
    }

    public String getFolderName() {
        return folderName;
    }

    public boolean isOcrRequested() {
        return ocrRequested;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
