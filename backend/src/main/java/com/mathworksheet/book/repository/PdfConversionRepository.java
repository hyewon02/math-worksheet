package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.PdfConversion;

public interface PdfConversionRepository extends JpaRepository<PdfConversion, Long> {
}
