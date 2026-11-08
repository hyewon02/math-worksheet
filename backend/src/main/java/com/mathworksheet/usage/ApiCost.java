package com.mathworksheet.usage;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 돈이 드는 외부 호출 한 번(V15). 저장본으로 대신한 호출은 남기지 않는다. 금액은 앱이 단가표로 계산한 어림값 */
@Entity
@Table(name = "api_cost")
public class ApiCost {

    public static final String AI = "AI";
    public static final String MATHPIX = "MATHPIX";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "called_at", nullable = false)
    private LocalDateTime at;

    @Column(nullable = false, length = 20)
    private String service;

    /** AI 용도(예: 해설 요약) 또는 "PDF 글자 읽기" */
    @Column(nullable = false, length = 60)
    private String purpose;

    @Column(length = 80)
    private String model;

    @Column(name = "input_tokens", nullable = false)
    private int inputTokens;

    @Column(name = "output_tokens", nullable = false)
    private int outputTokens;

    @Column(nullable = false)
    private int pages;

    @Column(nullable = false)
    private double dollars;

    protected ApiCost() {
    }

    public ApiCost(LocalDateTime at, String service, String purpose, String model, int inputTokens, int outputTokens, int pages,
                   double dollars) {
        this.at = at;
        this.service = service;
        this.purpose = purpose;
        this.model = model;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.pages = pages;
        this.dollars = dollars;
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getAt() {
        return at;
    }

    public String getService() {
        return service;
    }

    public String getPurpose() {
        return purpose;
    }

    public String getModel() {
        return model;
    }

    public int getInputTokens() {
        return inputTokens;
    }

    public int getOutputTokens() {
        return outputTokens;
    }

    public int getPages() {
        return pages;
    }

    public double getDollars() {
        return dollars;
    }
}
