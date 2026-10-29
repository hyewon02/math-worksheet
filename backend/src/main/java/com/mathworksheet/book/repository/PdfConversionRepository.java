package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.PdfConversion;

public interface PdfConversionRepository extends JpaRepository<PdfConversion, Long> {

    List<PdfConversion> findByBookFileIdOrderByFilePageAsc(Long bookFileId);
}
