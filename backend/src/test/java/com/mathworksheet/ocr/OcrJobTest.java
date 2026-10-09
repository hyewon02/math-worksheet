package com.mathworksheet.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.OcrJobStatus;

class OcrJobTest {

    final LocalDateTime now = LocalDateTime.of(2026, 10, 9, 10, 0);

    @Test
    void 일시_오류는_간격을_늘려_가며_3회까지_다시_하고_그다음은_실패다() {
        OcrJob job = new OcrJob(null);

        job.start();
        job.fail("서버 오류", true, false, now);
        assertThat(job.getStatus()).isEqualTo(OcrJobStatus.WAITING);
        assertThat(job.getNextAttemptAt()).isEqualTo(now.plusSeconds(2));

        job.start();
        job.fail("서버 오류", true, false, now);
        assertThat(job.getNextAttemptAt()).isEqualTo(now.plusSeconds(4));

        job.start();
        job.fail("서버 오류", true, false, now);
        assertThat(job.getStatus()).isEqualTo(OcrJobStatus.FAILED);
        assertThat(job.getAttempts()).isEqualTo(3);
    }

    @Test
    void 키_오류는_다시_하지_않고_바로_실패_목록에_올린다() {
        OcrJob job = new OcrJob(null);
        job.start();
        job.fail("키가 맞지 않습니다", false, true, now);

        assertThat(job.getStatus()).isEqualTo(OcrJobStatus.FAILED);
        assertThat(job.isKeyProblem()).isTrue();
    }

    @Test
    void 사람이_다시_시도하면_대기로_돌아가고_시도_횟수를_새로_센다() {
        OcrJob job = new OcrJob(null);
        job.start();
        job.fail("키가 맞지 않습니다", false, true, now);

        job.retryByUser();

        assertThat(job.getStatus()).isEqualTo(OcrJobStatus.WAITING);
        assertThat(job.getAttempts()).isZero();
    }
}
