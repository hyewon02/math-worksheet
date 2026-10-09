package com.mathworksheet.ocr.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.mathworksheet.ocr.domain.UploadBatch;

public interface UploadBatchRepository extends JpaRepository<UploadBatch, Long> {

    List<UploadBatch> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    /** 교재명 자동완성: 이전에 입력한 교재명(사진 등록 + 문제은행) */
    @Query("""
            select distinct b.textbook from UploadBatch b
            union
            select distinct p.textbook from Problem p where p.textbook is not null and p.deletedAt is null
            """)
    List<String> findAllTextbooks();
}
