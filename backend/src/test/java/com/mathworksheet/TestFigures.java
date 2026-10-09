package com.mathworksheet;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import com.mathworksheet.config.AppPaths;

/**
 * 테스트용 그림 폴더 비우기. 테스트 DB는 실행마다 비어 문제 id가 다시 쓰이지만 그림 파일은 build/test-data에 남는다.
 * 남은 파일 때문에 "지운 그림 이름은 다시 쓰지 않는다" 규칙이 다른 이름(p1_2)을 고르지 않도록, 그림 이름을 확인하는
 * 테스트는 시작할 때 이것을 부른다.
 */
public final class TestFigures {

    private TestFigures() {
    }

    public static void clean(AppPaths paths) {
        Path dir = paths.figures();
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                if (!p.equals(dir)) {
                    Files.deleteIfExists(p);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
