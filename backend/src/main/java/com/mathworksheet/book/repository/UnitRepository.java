package com.mathworksheet.book.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.Unit;

public interface UnitRepository extends JpaRepository<Unit, Long> {

    List<Unit> findByBookIdOrderBySortOrderAsc(Long bookId);
}
