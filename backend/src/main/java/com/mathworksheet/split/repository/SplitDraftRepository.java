package com.mathworksheet.split.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.mathworksheet.split.domain.SplitDraft;

import jakarta.persistence.LockModeType;

public interface SplitDraftRepository extends JpaRepository<SplitDraft, Long> {

    /**
     * OCR 작업 스레드 여러 개가 같은 묶음의 초안에 추천을 넣을 때 차례로 쓰게 한다(행 잠금).
     * 낙관적 잠금만 쓰면 동시에 끝난 사진의 추천 저장이 실패한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from SplitDraft d where d.batchId = :batchId")
    Optional<SplitDraft> findForUpdate(Long batchId);
}
