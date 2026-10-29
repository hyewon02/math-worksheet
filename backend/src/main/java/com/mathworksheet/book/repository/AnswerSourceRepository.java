package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.AnswerSource;

public interface AnswerSourceRepository extends JpaRepository<AnswerSource, Long> {

    void deleteByBookId(Long bookId);
}
