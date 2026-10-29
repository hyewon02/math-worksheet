package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.BookImport;

public interface BookImportRepository extends JpaRepository<BookImport, Long> {
}
