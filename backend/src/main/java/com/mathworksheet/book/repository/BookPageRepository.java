package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.BookPage;

public interface BookPageRepository extends JpaRepository<BookPage, Long> {
}
