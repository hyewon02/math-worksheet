package com.mathworksheet.split.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 확정 전 나누기 결과(업로드 묶음 하나에 하나). 내용은 {@link com.mathworksheet.split.SplitDraftContent} JSON.
 * 두 선생님이 같은 묶음을 동시에 나누면 version으로 충돌을 잡는다.
 */
@Entity
@Table(name = "split_draft")
public class SplitDraft {

    @Id
    @Column(name = "upload_batch_id")
    private Long batchId;

    @Lob
    @Column(nullable = false)
    private String draft;

    @Version
    private Long version;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected SplitDraft() {
    }

    public SplitDraft(Long batchId, String draft) {
        this.batchId = batchId;
        this.draft = draft;
    }

    public void replace(String draft) {
        this.draft = draft;
    }

    public Long getBatchId() {
        return batchId;
    }

    public String getDraft() {
        return draft;
    }

    public Long getVersion() {
        return version;
    }
}
