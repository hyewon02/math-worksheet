package com.mathworksheet.ocr.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import com.mathworksheet.ocr.domain.OcrJobStatus;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.review.FakeOcrEngine;
import com.mathworksheet.split.MathpixFixture;
import com.mathworksheet.split.service.SplitService;

/**
 * 같은 묶음의 사진들이 여러 작업 스레드에서 동시에 끝나도 원문과 나누기 추천이 모두 저장된다.
 * (개발용 실행에서 스레드 3개가 나누기 초안을 동시에 처음 만들다 기본키가 겹쳐 4장이 실패한 문제의 회귀 테스트)
 * 트랜잭션 롤백 없이 실제 스레드로 돌린다.
 */
@SpringBootTest
@Import(OcrWorkerConcurrencyTest.FakeEngineConfig.class)
class OcrWorkerConcurrencyTest {

    @TestConfiguration
    static class FakeEngineConfig {
        @Bean
        @Primary
        FakeOcrEngine fakeOcrEngine() {
            return new FakeOcrEngine();
        }
    }

    @Autowired
    FakeOcrEngine engine;

    @Autowired
    PhotoRegistrationService registration;

    @Autowired
    OcrJobService ocr;

    @Autowired
    OcrWorker worker;

    @Autowired
    OcrJobRepository jobs;

    @Autowired
    SplitService split;

    @Autowired
    OcrBudget budget;

    @Test
    void 같은_묶음의_사진이_동시에_끝나도_추천이_모두_저장된다() throws Exception {
        int photos = 6;
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < photos; i++) {
            String content = "concurrent-" + UUID.randomUUID();
            engine.answer(content, MathpixFixture.page(1000, 1400)
                    .text("\n" + (i + 1) + " 문제 " + i, 100, 100, 500, 30).json());
            files.add(new MockMultipartFile("files", "p" + i + ".jpg", "image/jpeg", content.getBytes(StandardCharsets.UTF_8)));
        }
        int callsBefore = budget.estimate(0).monthCalls();
        Long batchId = registration.registerUploads(files, "동시 처리", "중1", null).id();
        ocr.start(batchId, false);

        List<OcrWorker.Claimed> claimed = worker.claim(photos, LocalDateTime.now());
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (OcrWorker.Claimed c : claimed) {
                futures.add(pool.submit(() -> worker.process(c)));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdown();
        }

        assertThat(jobs.findByImageBatchId(batchId)).extracting(j -> j.getStatus()).containsOnly(OcrJobStatus.DONE);
        assertThat(split.view(batchId).items()).hasSize(photos);
        // 동시에 세도 호출 수를 잃지 않는다
        assertThat(budget.estimate(0).monthCalls()).isEqualTo(callsBefore + photos);
    }
}
