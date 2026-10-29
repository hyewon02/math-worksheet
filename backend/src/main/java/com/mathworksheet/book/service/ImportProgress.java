package com.mathworksheet.book.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 오래 걸리는 단계(분석·AI 처리)의 진행 상황. 단계 하나가 한 트랜잭션이라 끝나기 전에는 DB에 보이지 않으므로,
 * 화면이 읽을 수 있게 메모리에 따로 둔다. 앱을 다시 켜면 없어지고, 작업은 DB 상태에서 다시 시작한다.
 */
@Component
public class ImportProgress {

    public record Now(String detail, int percent) {
    }

    private final Map<Long, Now> byBook = new ConcurrentHashMap<>();

    public void update(Long bookId, String detail, int done, int total) {
        byBook.put(bookId, new Now(detail, total <= 0 ? 0 : Math.min(99, done * 100 / total)));
    }

    public void clear(Long bookId) {
        byBook.remove(bookId);
    }

    public Optional<Now> get(Long bookId) {
        return Optional.ofNullable(byBook.get(bookId));
    }
}
