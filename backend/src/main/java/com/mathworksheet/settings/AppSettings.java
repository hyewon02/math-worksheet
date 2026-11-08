package com.mathworksheet.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;

/**
 * 설정 화면에서 바꾸는 값(6-3): 학원 이름, 월 사용 한도(원). 키와 같은 settings.json에 둔다(서버 PC에만).
 * 비어 있으면 학원 이름은 application.yml 값, 한도는 없음.
 */
@Component
public class AppSettings {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AppPaths paths;
    private final AppProperties properties;

    public AppSettings(AppPaths paths, AppProperties properties) {
        this.paths = paths;
        this.properties = properties;
    }

    public record Values(String academyName, Integer monthLimitWon) {
    }

    public synchronized Values get() {
        JsonNode root = read();
        String name = root.path("academyName").asText("");
        Integer limit = root.hasNonNull("monthLimitWon") && root.get("monthLimitWon").asInt() > 0 ? root.get("monthLimitWon").asInt() : null;
        return new Values(name.isBlank() ? properties.academyName() : name, limit);
    }

    /** @param academyName 빈 값이면 기본값으로 @param monthLimitWon null이나 0이면 한도 없음 */
    public synchronized Values set(String academyName, Integer monthLimitWon) {
        ObjectNode root = read() instanceof ObjectNode o ? o : JSON.createObjectNode();
        if (academyName == null || academyName.isBlank()) {
            root.remove("academyName");
        } else {
            root.put("academyName", academyName.strip());
        }
        if (monthLimitWon == null || monthLimitWon <= 0) {
            root.remove("monthLimitWon");
        } else {
            root.put("monthLimitWon", monthLimitWon);
        }
        write(root);
        return get();
    }

    private JsonNode read() {
        Path file = paths.settingsFile();
        try {
            return Files.exists(file) && Files.size(file) > 0 ? JSON.readTree(file.toFile()) : JSON.createObjectNode();
        } catch (IOException e) {
            throw new UncheckedIOException("설정 파일을 읽을 수 없습니다", e);
        }
    }

    private void write(ObjectNode root) {
        Path file = paths.settingsFile();
        try {
            Files.createDirectories(file.getParent());
            JSON.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), root);
        } catch (IOException e) {
            throw new UncheckedIOException("설정 파일을 저장할 수 없습니다", e);
        }
    }
}
