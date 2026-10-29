package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.BookPage;

public interface BookPageRepository extends JpaRepository<BookPage, Long> {

    List<BookPage> findByBookFileIdOrderByFilePageAsc(Long bookFileId);
}
