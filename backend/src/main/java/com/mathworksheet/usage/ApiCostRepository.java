package com.mathworksheet.usage;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ApiCostRepository extends JpaRepository<ApiCost, Long> {

    List<ApiCost> findTop50ByOrderByIdDesc();

    /** 기간별 합계: [서비스, 용도, 호출 수, 달러, 쪽 수] */
    @Query("select c.service, c.purpose, count(c), sum(c.dollars), sum(c.pages) from ApiCost c where c.at >= ?1 "
            + "group by c.service, c.purpose order by sum(c.dollars) desc")
    List<Object[]> sumSince(LocalDateTime from);
}
