package com.mathworksheet.book.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 유형(풀이 방법이 같은 문제 묶음). 표준 단원(소단원) 아래 공통 목록이다. 선생님이 대표 유형을 확인한다 */
@Entity
@Table(name = "problem_type")
public class SolvingType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "standard_unit_id", nullable = false)
    private Long standardUnitId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "representative", nullable = false)
    private boolean representative;

    @Column(name = "confirmed", nullable = false)
    private boolean confirmed;

    protected SolvingType() {
    }

    public SolvingType(Long standardUnitId, String name, String description, boolean representative, boolean confirmed) {
        this.standardUnitId = standardUnitId;
        this.name = name;
        this.description = description;
        this.representative = representative;
        this.confirmed = confirmed;
    }

    public Long getId() {
        return id;
    }

    public Long getStandardUnitId() {
        return standardUnitId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isRepresentative() {
        return representative;
    }

    public void setRepresentative(boolean representative) {
        this.representative = representative;
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public void setConfirmed(boolean confirmed) {
        this.confirmed = confirmed;
    }
}
