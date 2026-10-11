package com.mathworksheet.ocr.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.ocr.domain.SourceImage;

public interface SourceImageRepository extends JpaRepository<SourceImage, Long> {

    Optional<SourceImage> findBySha256(String sha256);

    List<SourceImage> findBySha256In(Collection<String> sha256);

    List<SourceImage> findByBatchIdOrderBySortOrderAscIdAsc(Long batchId);

    /** 원본 축소 후보: 나누기를 확정했고 아직 줄이지 않은 사진 */
    List<SourceImage> findBySplitConfirmedTrueAndDownscaledFalse();
}
