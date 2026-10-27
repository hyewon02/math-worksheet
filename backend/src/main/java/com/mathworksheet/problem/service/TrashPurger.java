package com.mathworksheet.problem.service;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 하루 한 번 하는 정리: 휴지통(30일 지난 문제). v2에서는 휴지통 대신 "제외"를 쓰므로 데이터 모델 정리(1단계) 때 없앤다.
 * 서버 PC는 매일 켜졌다 꺼지므로 정해진 시각 대신 켜질 때 한 번, 그 뒤 하루마다 돈다(백업과 같은 방식, 설계서 10장).
 */
@Component
public class TrashPurger {

    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    private final ProblemLifecycleService lifecycle;

    public TrashPurger(ProblemLifecycleService lifecycle) {
        this.lifecycle = lifecycle;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStart() {
        daily();
    }

    @Scheduled(fixedDelay = DAY_MS, initialDelay = DAY_MS)
    public void daily() {
        lifecycle.purge();
    }
}
