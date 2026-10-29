package com.mathworksheet.book.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.book.domain.SolvingType;

public interface SolvingTypeRepository extends JpaRepository<SolvingType, Long> {

    List<SolvingType> findByStandardUnitIdIn(Collection<Long> standardUnitIds);

    Optional<SolvingType> findByStandardUnitIdAndName(Long standardUnitId, String name);
}
