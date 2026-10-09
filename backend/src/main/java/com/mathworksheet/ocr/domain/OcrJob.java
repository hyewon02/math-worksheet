package com.mathworksheet.ocr.domain;

import java.time.Duration;
import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * OCR 작업(사진 1장 = 1건). 상태는 DB에 두어 서버가 다시 켜져도 이어서 처리한다.
 * 일시 오류는 간격을 늘려 가며 최대 {@link #MAX_ATTEMPTS}회, 인증·결제 오류는 바로 실패(설계서 5장 2단계).
 */
@Entity
@Table(name = "ocr_job")
public class OcrJob {

    public static final int MAX_ATTEMPTS = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_image_id")
    private SourceImage image;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private OcrJobStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "error_message", length = 2000)
    private String errorMessage;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "key_problem", nullable = false)
    private boolean keyProblem;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected OcrJob() {
    }

    public OcrJob(SourceImage image) {
        this.image = image;
        this.status = OcrJobStatus.WAITING;
    }

    public void start() {
        this.status = OcrJobStatus.RUNNING;
        this.attempts++;
    }

    public void succeed() {
        this.status = OcrJobStatus.DONE;
        this.errorMessage = null;
        this.nextAttemptAt = null;
        this.keyProblem = false;
    }

    /**
     * @param retryable  일시 오류면 true. 시도 횟수가 남았으면 대기로 돌려 나중에 다시 한다
     * @param keyProblem 인증·결제 오류
     */
    public void fail(String message, boolean retryable, boolean keyProblem, LocalDateTime now) {
        this.errorMessage = message;
        this.keyProblem = keyProblem;
        if (retryable && attempts < MAX_ATTEMPTS) {
            this.status = OcrJobStatus.WAITING;
            this.nextAttemptAt = now.plus(backoff(attempts));
        } else {
            this.status = OcrJobStatus.FAILED;
            this.nextAttemptAt = null;
        }
    }

    /** 실패 목록에서 사람이 다시 시도(설계서 5장 "실패 → 대기"). 시도 횟수를 새로 센다 */
    public void retryByUser() {
        this.status = OcrJobStatus.WAITING;
        this.attempts = 0;
        this.nextAttemptAt = null;
    }

    /** 서버가 처리 도중 꺼졌을 때. 응답을 받았는지 모르므로 시도 횟수는 그대로 두고 대기로 돌린다 */
    public void interrupted() {
        this.status = OcrJobStatus.WAITING;
        this.nextAttemptAt = null;
    }

    /** 2초, 4초 */
    static Duration backoff(int attempts) {
        return Duration.ofSeconds(2L * attempts);
    }

    public Long getId() {
        return id;
    }

    public SourceImage getImage() {
        return image;
    }

    public OcrJobStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public boolean isKeyProblem() {
        return keyProblem;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
