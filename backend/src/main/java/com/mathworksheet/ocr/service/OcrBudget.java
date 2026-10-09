package com.mathworksheet.ocr.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.ocr.domain.ApiUsage;
import com.mathworksheet.ocr.repository.ApiUsageRepository;

/**
 * 사용량과 예상 요금(설계서 10장). 앱이 센 대략치다. 사진 1장 $0.002, 텍스트가 12줄을 넘으면 페이지 요금 $0.005.
 * 새 사진의 예상 요금은 쪽 사진 대부분이 페이지 요금이므로 $0.005로 넉넉히 잡는다.
 * 월 한도는 설정 파일(settings.json)의 {@code monthlyLimitUsd}. 없으면 한도 없음.
 */
@Service
public class OcrBudget {

    private static final Logger log = LoggerFactory.getLogger(OcrBudget.class);

    static final BigDecimal IMAGE_PRICE = new BigDecimal("0.002");
    static final BigDecimal PAGE_PRICE = new BigDecimal("0.005");
    /** 이 줄 수를 넘으면 페이지 요금으로 본다 */
    static final int PAGE_LINES = 12;

    private final ApiUsageRepository usage;
    private final Path settingsFile;
    private final Clock clock;
    private final ObjectMapper json = new ObjectMapper();

    private final TransactionTemplate newTransaction;

    @Autowired
    public OcrBudget(ApiUsageRepository usage, AppPaths paths, PlatformTransactionManager transactionManager) {
        this(usage, paths.settingsFile(), Clock.systemDefaultZone(), transactionManager);
    }

    OcrBudget(ApiUsageRepository usage, Path settingsFile, Clock clock, PlatformTransactionManager transactionManager) {
        this.usage = usage;
        this.settingsFile = settingsFile;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * @param newImages     이번에 OCR할 사진 수
     * @param estimatedUsd  이번 OCR 예상 요금
     * @param monthUsd      이번 달 지금까지 예상 요금
     * @param limitUsd      월 한도(없으면 null)
     * @param overLimit     이번 OCR까지 하면 한도를 넘음
     */
    public record Estimate(int newImages, BigDecimal estimatedUsd, int monthCalls, BigDecimal monthUsd,
                           BigDecimal limitUsd, boolean overLimit) {
    }

    @Transactional(readOnly = true)
    public Estimate estimate(int newImages) {
        BigDecimal month = usage.findById(currentMonth()).map(OcrBudget::cost).orElse(BigDecimal.ZERO);
        int calls = usage.findById(currentMonth()).map(ApiUsage::getCallCount).orElse(0);
        BigDecimal estimated = PAGE_PRICE.multiply(BigDecimal.valueOf(newImages));
        BigDecimal limit = monthlyLimit().orElse(null);
        boolean over = limit != null && newImages > 0 && month.add(estimated).compareTo(limit) > 0;
        return new Estimate(newImages, estimated.setScale(3, RoundingMode.HALF_UP), calls,
                month.setScale(3, RoundingMode.HALF_UP), limit, over);
    }

    /**
     * Mathpix를 실제로 부른 뒤 센다. 작업 스레드 여러 개가 동시에 부르므로 DB 안에서 더하고(UPDATE … + 1),
     * 이번 달 행이 없으면 별도 트랜잭션에서 만든다(동시에 만들다 겹치면 한쪽은 무시).
     */
    @Transactional
    public void record(int textLines) {
        String month = currentMonth();
        int page = textLines > PAGE_LINES ? 1 : 0;
        if (usage.increment(month, page) == 0) {
            try {
                newTransaction.executeWithoutResult(s -> {
                    if (!usage.existsById(month)) {
                        usage.saveAndFlush(new ApiUsage(month));
                    }
                });
            } catch (DataIntegrityViolationException alreadyCreated) {
                // 다른 스레드가 먼저 만들었다
            }
            usage.increment(month, page);
        }
    }

    static BigDecimal cost(ApiUsage u) {
        int pages = u.getPageEstimate();
        return PAGE_PRICE.multiply(BigDecimal.valueOf(pages))
                .add(IMAGE_PRICE.multiply(BigDecimal.valueOf(u.getCallCount() - pages)));
    }

    String currentMonth() {
        return YearMonth.now(clock).toString();
    }

    private Optional<BigDecimal> monthlyLimit() {
        if (!Files.exists(settingsFile)) {
            return Optional.empty();
        }
        try {
            JsonNode limit = json.readTree(settingsFile.toFile()).path("monthlyLimitUsd");
            return limit.isNumber() && limit.decimalValue().signum() > 0 ? Optional.of(limit.decimalValue()) : Optional.empty();
        } catch (IOException e) {
            log.warn("설정 파일을 읽지 못해 월 한도 없이 진행합니다: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
