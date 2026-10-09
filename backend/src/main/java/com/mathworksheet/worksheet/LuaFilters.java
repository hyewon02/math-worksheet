package com.mathworksheet.worksheet;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

import org.springframework.core.io.ClassPathResource;

/**
 * 문제지 Lua 필터 두 개의 위치. 적용 순서는 표 변환 → 문제지 서식이다.
 * <ul>
 *   <li>{@code latex-tables.lua}: 본문의 LaTeX 표(tabular/table)를 Word 표로 바꾼다(설계서 9장 "표" 1).
 *       문제지 생성, 시험 변환, 역변환 비교(원고 쪽)가 모두 이 필터를 거친다.</li>
 *   <li>{@code worksheet.lua}: 번호·보기 배치·풀이 공간·표 너비 등 서식(설계서 8장). 표 너비 조정이 변환된 표에도
 *       먹도록 표 변환 다음에 둔다.</li>
 * </ul>
 * 필터는 jar 안에 있으므로 pandoc이 읽을 수 있게 {@link #extract(Path)}로 작업 폴더에 꺼내 쓴다.
 */
public record LuaFilters(Path tables, Path worksheet) {

    static final String RESOURCE_DIR = "worksheet/filters/";
    public static final String TABLES_FILE = "latex-tables.lua";
    public static final String WORKSHEET_FILE = "worksheet.lua";

    /** 이미 파일로 있는 필터 폴더(저장소의 worksheet/filters, CLI·테스트용) */
    public static LuaFilters in(Path dir) {
        return new LuaFilters(dir.resolve(TABLES_FILE), dir.resolve(WORKSHEET_FILE));
    }

    /** jar 안의 필터 두 개를 {@code dir}에 꺼낸다(덮어쓴다) */
    public static LuaFilters extract(Path dir) {
        LuaFilters filters = in(dir);
        copy(TABLES_FILE, filters.tables());
        copy(WORKSHEET_FILE, filters.worksheet());
        return filters;
    }

    /** pandoc 인자. 순서가 중요하다(표 변환 먼저) */
    public List<String> pandocArguments() {
        return List.of("--lua-filter=" + tables.toAbsolutePath(), "--lua-filter=" + worksheet.toAbsolutePath());
    }

    private static void copy(String name, Path target) {
        try (InputStream in = new ClassPathResource(RESOURCE_DIR + name).getInputStream()) {
            Files.createDirectories(target.toAbsolutePath().getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Lua 필터를 준비할 수 없습니다: " + RESOURCE_DIR + name, e);
        }
    }
}
