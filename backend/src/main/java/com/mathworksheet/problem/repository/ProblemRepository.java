package com.mathworksheet.problem.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ReviewStatus;

public interface ProblemRepository extends JpaRepository<Problem, Long>, JpaSpecificationExecutor<Problem> {

    /** 검수 순서: 먼저 나눈 문제부터 */
    Optional<Problem> findFirstByReviewStatusAndDeletedAtIsNullAndIdGreaterThanOrderByIdAsc(ReviewStatus status, Long afterId);

    List<Problem> findByReviewStatusAndDeletedAtIsNullOrderByIdAsc(ReviewStatus status, Pageable pageable);

    long countByReviewStatusAndDeletedAtIsNull(ReviewStatus status);

    long countByGroupIdAndDeletedAtIsNull(Long groupId);
}
