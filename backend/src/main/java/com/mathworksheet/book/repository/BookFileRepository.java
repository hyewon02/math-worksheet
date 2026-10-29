package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.BookFile;

public interface BookFileRepository extends JpaRepository<BookFile, Long> {

    List<BookFile> findByBookIdOrderBySortOrderAsc(Long bookId);
}
