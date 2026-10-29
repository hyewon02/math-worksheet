package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.StandardUnit;

public interface StandardUnitRepository extends JpaRepository<StandardUnit, Long> {

    List<StandardUnit> findByGradeOrderBySortOrderAsc(int grade);
}
