package com.mathworksheet.book.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Unit;

public interface UnitRepository extends JpaRepository<Unit, Long> {
}
