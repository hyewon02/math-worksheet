package com.mathworksheet.ocr.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 한 달 Mathpix 사용량(설계서 10장 "사용량 표시"). 앱이 센 대략치이며 정확한 금액은 Mathpix 청구서가 기준이다.
 */
@Entity
@Table(name = "api_usage")
public class ApiUsage {

    /** 예: 2026-10 */
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "year_month", length = 7)
    private String yearMonth;

    @Column(name = "call_count", nullable = false)
    private int callCount;

    /** 페이지 요금으로 청구될 것으로 보는 호출 수(텍스트 12줄 초과) */
    @Column(name = "page_estimate", nullable = false)
    private int pageEstimate;

    protected ApiUsage() {
    }

    public ApiUsage(String yearMonth) {
        this.yearMonth = yearMonth;
    }

    public String getYearMonth() {
        return yearMonth;
    }

    public int getCallCount() {
        return callCount;
    }

    public int getPageEstimate() {
        return pageEstimate;
    }
}
