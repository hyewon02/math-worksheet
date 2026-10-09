package com.mathworksheet.problem.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.mathworksheet.problem.domain.Tag;

public interface TagRepository extends JpaRepository<Tag, Long> {

    Optional<Tag> findByName(String name);

    /** 태그 자동완성 */
    List<Tag> findTop20ByNameContainingOrderByNameAsc(String keyword);
}
