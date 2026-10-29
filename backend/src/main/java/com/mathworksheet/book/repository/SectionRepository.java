package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Section;

public interface SectionRepository extends JpaRepository<Section, Long> {

    List<Section> findByBookIdOrderByIdAsc(Long bookId);

    void deleteByBookId(Long bookId);
}
