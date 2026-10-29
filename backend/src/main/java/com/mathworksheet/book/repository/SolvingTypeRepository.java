package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.SolvingType;

public interface SolvingTypeRepository extends JpaRepository<SolvingType, Long> {
}
