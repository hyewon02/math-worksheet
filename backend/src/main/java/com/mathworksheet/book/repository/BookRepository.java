package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Book;

public interface BookRepository extends JpaRepository<Book, Long> {
}
