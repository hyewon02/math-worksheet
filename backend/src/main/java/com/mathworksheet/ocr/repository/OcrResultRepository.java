package com.mathworksheet.ocr.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.ocr.domain.OcrResult;

/** 원문은 저장(insert)과 조회만 한다 */
public interface OcrResultRepository extends JpaRepository<OcrResult, Long> {

    Optional<OcrResult> findByImageId(Long imageId);

    boolean existsByImageId(Long imageId);

    List<OcrResult> findByImageIdIn(Collection<Long> imageIds);
}
