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

    long countByGroupId(Long groupId);

    /** 휴지통: 최근에 지운 것부터 */
    List<Problem> findByDeletedAtIsNotNullOrderByDeletedAtDesc();

    /** 휴지통에서 30일이 지난 것 */
    List<Problem> findByDeletedAtBefore(java.time.LocalDateTime cutoff);

    List<Problem> findByOriginProblemId(Long originProblemId);

    /** 이 사진에서 나온 문제(휴지통 포함) */
    @org.springframework.data.jpa.repository.Query("select distinct p from Problem p join p.regions r where r.sourceImageId = :imageId")
    List<Problem> findByRegionImage(Long imageId);
}
