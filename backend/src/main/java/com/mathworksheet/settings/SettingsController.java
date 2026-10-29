package com.mathworksheet.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.common.LocalOnly;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.ocr.MathpixCredentials;
import com.mathworksheet.ocr.MathpixCredentialsProvider;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 설정 화면의 API 키(설계서 10장, CLAUDE.md 절대 원칙 3). 키는 서버 PC의 settings.json에만 두고, 화면에는 끝 4자리만 보낸다.
 * 바꾸기는 서버 PC에서만 된다. 키 제공자(Mathpix·LLM)는 settings.json을 가장 먼저 읽는다.
 */
@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    /** 화면에 보이는 키 상태: 가린 값(없으면 null) */
    public record KeyStatus(String mathpixAppId, String mathpix, String llm) {
    }

    /** 빈 값은 바꾸지 않는다. 지우려면 "-" */
    public record KeyUpdate(String mathpixAppId, String mathpixAppKey, String llmApiKey) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AppPaths paths;
    private final MathpixCredentialsProvider mathpix;
    private final LlmCredentialsProvider llm;

    public SettingsController(AppPaths paths, MathpixCredentialsProvider mathpix, LlmCredentialsProvider llm) {
        this.paths = paths;
        this.mathpix = mathpix;
        this.llm = llm;
    }

    @GetMapping("/keys")
    public KeyStatus keys() {
        var m = mathpix.get();
        return new KeyStatus(m.map(MathpixCredentials::appId).orElse(null), m.map(MathpixCredentials::maskedKey).orElse(null),
                llm.get().map(LlmCredentialsProvider::mask).orElse(null));
    }

    @PutMapping("/keys")
    public KeyStatus update(@RequestBody KeyUpdate body, HttpServletRequest http) {
        LocalOnly.require(http, "API 키 바꾸기");
        Path file = paths.settingsFile();
        try {
            ObjectNode root = Files.exists(file) && Files.size(file) > 0 && JSON.readTree(file.toFile()) instanceof ObjectNode o
                    ? o : JSON.createObjectNode();
            ObjectNode m = root.with("mathpix");
            put(m, "appId", body.mathpixAppId());
            put(m, "appKey", body.mathpixAppKey());
            put(root.with("llm"), "apiKey", body.llmApiKey());
            Files.createDirectories(file.getParent());
            JSON.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), root);
        } catch (IOException e) {
            throw new UncheckedIOException("설정 파일을 저장할 수 없습니다", e);
        }
        return keys();
    }

    private static void put(ObjectNode node, String field, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if ("-".equals(value.strip())) {
            node.remove(field);
        } else {
            node.put(field, value.strip());
        }
    }

    /** 테스트용: 저장된 JSON */
    JsonNode raw() throws IOException {
        return JSON.readTree(paths.settingsFile().toFile());
    }
}
