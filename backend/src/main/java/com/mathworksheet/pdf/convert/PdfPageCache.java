package com.mathworksheet.pdf.convert;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.pdf.inspect.PdfInspector;

/**
 * 변환 원문 캐시: "파일 해시 + 쪽" 단위(설계서 5장 A-1). 이미 변환한 쪽은 다시 부르지 않고, 없는 쪽만 변환한다.
 * <pre>
 * {root}/{sha256 앞 16자}/p{쪽}.json           Mathpix lines.json의 쪽 객체(원문, 읽기 전용)
 * {root}/{sha256 앞 16자}/runs/{시각}_p{범위}/  status.json, result.mmd(참고용)
 * </pre>
 * 실험 도구(E1)가 남긴 옛 형식 {@code {해시16}_p{범위}/lines.json}도 읽어 쪽 단위로 옮긴다.
 */
public class PdfPageCache {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter RUN = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Path root;

    public PdfPageCache(Path root) {
        this.root = root;
    }

    public record Outcome(Map<Integer, String> pages, SortedSet<Integer> converted) {
    }

    /**
     * @param maxNewPages 이번에 새로 변환해도 되는 쪽 수(비용 상한). 넘으면 변환하지 않고 멈춘다
     * @param converter   null이면 캐시만 쓴다(재생). 없는 쪽이 있으면 멈춘다
     */
    public Outcome get(Path pdf, SortedSet<Integer> pages, int maxNewPages, PdfConverter converter) {
        String key = PdfInspector.sha256(pdf).substring(0, 16);
        Path dir = root.resolve(key);
        importLegacy(key, dir);
        SortedSet<Integer> missing = new TreeSet<>();
        for (int p : pages) {
            if (!Files.exists(dir.resolve("p" + p + ".json"))) {
                missing.add(p);
            }
        }
        if (!missing.isEmpty()) {
            if (converter == null) {
                throw new IllegalStateException("저장된 변환 결과가 없는 쪽: " + PageSet.format(missing) + " (재생 모드라 변환하지 않습니다)");
            }
            if (missing.size() > maxNewPages) {
                throw new IllegalStateException("새로 변환할 쪽 " + missing.size() + "쪽이 상한 " + maxNewPages + "쪽을 넘습니다: "
                        + PageSet.format(missing));
            }
            PdfConverter.Result r = converter.convert(pdf, missing);
            store(dir, missing, r);
        }
        Map<Integer, String> out = new LinkedHashMap<>();
        for (int p : pages) {
            Path f = dir.resolve("p" + p + ".json");
            if (!Files.exists(f)) {
                throw new IllegalStateException("Mathpix 결과에 " + p + "쪽이 없습니다");
            }
            out.put(p, read(f));
        }
        return new Outcome(out, missing);
    }

    /** 캐시에 있는 쪽 번호 */
    public SortedSet<Integer> cached(Path pdf) {
        String key = PdfInspector.sha256(pdf).substring(0, 16);
        Path dir = root.resolve(key);
        importLegacy(key, dir);
        SortedSet<Integer> pages = new TreeSet<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> list = Files.list(dir)) {
                list.map(f -> f.getFileName().toString()).filter(n -> n.matches("p\\d+\\.json"))
                        .forEach(n -> pages.add(Integer.parseInt(n.substring(1, n.length() - 5))));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return pages;
    }

    private void store(Path dir, SortedSet<Integer> requested, PdfConverter.Result r) {
        try {
            Files.createDirectories(dir);
            for (Map.Entry<Integer, String> e : r.pages().entrySet()) {
                Files.writeString(dir.resolve("p" + e.getKey() + ".json"), e.getValue(), StandardCharsets.UTF_8);
            }
            Path run = dir.resolve("runs").resolve(LocalDateTime.now().format(RUN) + "_p" + PageSet.format(requested).replace(',', '_'));
            Files.createDirectories(run);
            Files.writeString(run.resolve("status.json"), r.status() == null ? "{}" : r.status(), StandardCharsets.UTF_8);
            if (r.mmd() != null) {
                Files.writeString(run.resolve("result.mmd"), r.mmd(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void importLegacy(String key, Path dir) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> list = Files.list(root)) {
            for (Path legacy : list.filter(p -> p.getFileName().toString().startsWith(key + "_p")).toList()) {
                Path lines = legacy.resolve("lines.json");
                if (!Files.exists(lines)) {
                    continue;
                }
                Files.createDirectories(dir);
                for (JsonNode page : JSON.readTree(read(lines)).path("pages")) {
                    Path f = dir.resolve("p" + page.path("page").asInt() + ".json");
                    if (!Files.exists(f)) {
                        Files.writeString(f, page.toString(), StandardCharsets.UTF_8);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path f) {
        try {
            return Files.readString(f, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
