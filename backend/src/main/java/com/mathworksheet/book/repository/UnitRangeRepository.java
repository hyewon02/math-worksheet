package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.UnitRange;

public interface UnitRangeRepository extends JpaRepository<UnitRange, Long> {

    List<UnitRange> findByUnitIdOrderByIdAsc(Long unitId);

    void deleteByUnitId(Long unitId);
}
