package com.mathworksheet.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * LLM 키 제공자(CLAUDE.md 절대 원칙 3). Mathpix 키 제공자와 같은 우선순위로 읽는다.
 * <ol>
 *   <li>설정 화면에 저장된 값(settings.json의 llm.apiKey)</li>
 *   <li>application-local.yml의 app.llm.api-key</li>
 *   <li>환경 변수 ANTHROPIC_API_KEY</li>
 * </ol>
 * 키는 로그·예외 메시지에 넣지 않는다. 화면·콘솔에는 {@link #mask(String)}로만 보인다.
 */
public class LlmCredentialsProvider {

    private final Path settingsFile;
    private final String localKey;
    private final Function<String, String> env;
    private final ObjectMapper json = new ObjectMapper();

    public LlmCredentialsProvider(Path settingsFile, String localKey, Function<String, String> env) {
        this.settingsFile = settingsFile;
        this.localKey = localKey;
        this.env = env;
    }

    /** Spring 없이 쓰는 개발용 CLI용 */
    public static LlmCredentialsProvider forCli(Path settingsFile, Path localYml) {
        String local = null;
        if (Files.exists(localYml)) {
            try (var in = Files.newInputStream(localYml)) {
                Map<String, Object> root = new org.yaml.snakeyaml.Yaml().load(in);
                Object app = root == null ? null : root.get("app");
                Object llm = app instanceof Map<?, ?> m ? m.get("llm") : null;
                Object key = llm instanceof Map<?, ?> m ? m.get("api-key") : null;
                local = key == null ? null : key.toString();
            } catch (IOException e) {
                throw new UncheckedIOException("키 파일을 읽을 수 없습니다: " + localYml.getFileName(), e);
            }
        }
        return new LlmCredentialsProvider(settingsFile, local, System::getenv);
    }

    public Optional<String> get() {
        return fromSettings().or(() -> usable(localKey)).or(() -> usable(env.apply("ANTHROPIC_API_KEY")));
    }

    private Optional<String> fromSettings() {
        if (settingsFile == null || !Files.exists(settingsFile)) {
            return Optional.empty();
        }
        try {
            JsonNode key = json.readTree(settingsFile.toFile()).path("llm").get("apiKey");
            return usable(key == null || key.isNull() ? null : key.asText());
        } catch (IOException e) {
            throw new UncheckedIOException("설정 파일을 읽을 수 없습니다: " + settingsFile, e);
        }
    }

    /** 예시 파일의 자리 표시 값은 키로 보지 않는다 */
    private static Optional<String> usable(String key) {
        return key == null || key.isBlank() || key.startsWith("your_") ? Optional.empty() : Optional.of(key.strip());
    }

    /** 화면 표시용: 끝 4자리만 */
    public static String mask(String key) {
        return key == null || key.length() < 4 ? "••••" : "••••" + key.substring(key.length() - 4);
    }
}
