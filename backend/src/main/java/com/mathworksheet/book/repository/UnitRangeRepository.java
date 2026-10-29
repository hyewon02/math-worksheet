package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.UnitRange;

public interface UnitRangeRepository extends JpaRepository<UnitRange, Long> {
}
