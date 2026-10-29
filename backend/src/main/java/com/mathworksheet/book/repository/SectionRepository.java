package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Section;

public interface SectionRepository extends JpaRepository<Section, Long> {
}
