package com.mathworksheet.book.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 책 등록의 오래 걸리는 단계(변환·분석)를 하나씩 처리한다. 상태가 DB에 있으므로 앱을 다시 켜면 남은 단계부터 이어 간다.
 * 테스트는 app.import.worker-enabled=false로 끄고 {@link BookImportService#processNext()}를 직접 부른다.
 */
@Component
@ConditionalOnProperty(name = "app.import.worker-enabled", havingValue = "true", matchIfMissing = true)
public class BookImportWorker {

    private static final Logger log = LoggerFactory.getLogger(BookImportWorker.class);

    private final BookImportService service;

    public BookImportWorker(BookImportService service) {
        this.service = service;
    }

    @Scheduled(fixedDelay = 2000, initialDelay = 5000)
    public void tick() {
        try {
            // 남은 작업이 있으면 이어서 처리한다(한 번에 한 단계)
            while (service.processNext()) {
                Thread.onSpinWait();
            }
        } catch (RuntimeException e) {
            log.error("책 등록 작업 실행 오류", e);
        }
    }
}
