package com.mathworksheet.ocr.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.OcrJobStatus;

public interface OcrJobRepository extends JpaRepository<OcrJob, Long> {

    Optional<OcrJob> findByImageId(Long imageId);

    List<OcrJob> findByImageBatchId(Long batchId);

    List<OcrJob> findByStatus(OcrJobStatus status);

    List<OcrJob> findByStatusOrderByUpdatedAtDesc(OcrJobStatus status);

    long countByStatus(OcrJobStatus status);

    /** 지금 처리할 수 있는 대기 작업. 다시 시도할 시각이 안 된 것은 뺀다. 묶음·파일명 순 */
    @Query("""
            select j from OcrJob j join fetch j.image i
            where j.status = com.mathworksheet.ocr.domain.OcrJobStatus.WAITING
              and (j.nextAttemptAt is null or j.nextAttemptAt <= :now)
            order by i.batch.id, i.sortOrder, j.id
            """)
    List<OcrJob> findRunnable(LocalDateTime now, Pageable pageable);
}
