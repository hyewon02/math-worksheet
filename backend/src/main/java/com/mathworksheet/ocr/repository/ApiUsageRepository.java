package com.mathworksheet.ocr.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.mathworksheet.ocr.domain.ApiUsage;

public interface ApiUsageRepository extends JpaRepository<ApiUsage, String> {

    /**
     * 호출 수를 DB 안에서 더한다. 작업 스레드 여러 개가 동시에 세도 읽고-더하고-쓰기 사이에 숫자를 잃지 않는다.
     *
     * @return 바뀐 행 수(0이면 이번 달 행이 아직 없음)
     */
    @Modifying(flushAutomatically = true)
    @Query("update ApiUsage u set u.callCount = u.callCount + 1, u.pageEstimate = u.pageEstimate + :page "
            + "where u.yearMonth = :yearMonth")
    int increment(String yearMonth, int page);
}
