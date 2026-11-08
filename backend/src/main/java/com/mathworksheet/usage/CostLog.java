package com.mathworksheet.usage;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용 요금 기록과 집계(11-08 사용자 요청, 설계서 6-3 "사용량·예상 요금"의 먼저 만든 부분).
 * 기록 실패가 실제 작업(등록·시험지)을 막지 않게 하고, 호출한 쪽 트랜잭션과 따로 저장한다(작업이 되돌려져도 낸 돈은 남김).
 */
@Service
public class CostLog {

    private static final Logger log = LoggerFactory.getLogger(CostLog.class);
    /** Mathpix PDF 쪽당(10-27 확인, BookQueryService.MATHPIX_PER_PAGE와 같음) */
    public static final double MATHPIX_PER_PAGE = 0.005;

    private final ApiCostRepository costs;

    public CostLog(ApiCostRepository costs) {
        this.costs = costs;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ai(String purpose, String model, int inputTokens, int outputTokens, double dollars) {
        save(new ApiCost(LocalDateTime.now().withNano(0), ApiCost.AI, purpose, model, inputTokens, outputTokens, 0, dollars));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void mathpix(int pages) {
        if (pages > 0) {
            save(new ApiCost(LocalDateTime.now().withNano(0), ApiCost.MATHPIX, "PDF 글자 읽기", null, 0, 0, pages,
                    pages * MATHPIX_PER_PAGE));
        }
    }

    private void save(ApiCost c) {
        try {
            costs.save(c);
        } catch (RuntimeException e) {
            log.warn("사용 요금 기록 실패({} {}): {}", c.getService(), c.getPurpose(), e.getMessage());
        }
    }

    /** @param calls 호출 수, @param pages Mathpix 쪽 수 */
    public record Line(String service, String purpose, long calls, double dollars, long pages) {
    }

    public record Period(double dollars, double aiDollars, double mathpixDollars, long calls, List<Line> lines) {
    }

    public record Recent(String at, String service, String purpose, String model, int inputTokens, int outputTokens, int pages,
                         double dollars) {
    }

    public record Summary(Period today, Period month, Period total, List<Recent> recent) {
    }

    @Transactional(readOnly = true)
    public Summary summary() {
        LocalDate today = LocalDate.now();
        return new Summary(period(today.atStartOfDay()), period(today.withDayOfMonth(1).atStartOfDay()),
                period(LocalDateTime.of(2000, 1, 1, 0, 0)),
                costs.findTop50ByOrderByIdDesc().stream().map(c -> new Recent(c.getAt().toString(), c.getService(), c.getPurpose(),
                        c.getModel(), c.getInputTokens(), c.getOutputTokens(), c.getPages(), c.getDollars())).toList());
    }

    private Period period(LocalDateTime from) {
        List<Line> lines = new ArrayList<>();
        double ai = 0;
        double mathpix = 0;
        long calls = 0;
        for (Object[] row : costs.sumSince(from)) {
            Line l = new Line((String) row[0], (String) row[1], ((Number) row[2]).longValue(), ((Number) row[3]).doubleValue(),
                    row[4] == null ? 0 : ((Number) row[4]).longValue());
            lines.add(l);
            calls += l.calls();
            if (ApiCost.AI.equals(l.service())) {
                ai += l.dollars();
            } else {
                mathpix += l.dollars();
            }
        }
        return new Period(ai + mathpix, ai, mathpix, calls, List.copyOf(lines));
    }
}
