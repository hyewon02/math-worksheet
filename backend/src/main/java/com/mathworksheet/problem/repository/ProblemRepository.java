package com.mathworksheet.problem.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.QualityStatus;

public interface ProblemRepository extends JpaRepository<Problem, Long>, JpaSpecificationExecutor<Problem> {

    long countByGroupId(Long groupId);

    long countByQualityStatus(QualityStatus status);

    List<Problem> findByOriginProblemId(Long originProblemId);

    /** 책의 원본 문제(변형 제외) */
    List<Problem> findByBookIdAndOriginProblemIdIsNull(Long bookId);
}
