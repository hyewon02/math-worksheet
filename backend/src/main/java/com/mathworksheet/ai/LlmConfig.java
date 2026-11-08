package com.mathworksheet.ai;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;

/**
 * LLM 연결(CLAUDE.md 절대 원칙 2·3). 키 제공자와 Claude 구현. 같은 요청 저장본·비용 상한은 쓰는 쪽이 실행마다
 * {@link CachedLlmClient}로 감싼다(책 한 권 등록마다 상한이 따로).
 */
@Configuration
public class LlmConfig {

    @Bean
    public LlmCredentialsProvider llmCredentialsProvider(AppPaths paths, AppProperties properties) {
        return new LlmCredentialsProvider(paths.settingsFile(), properties.llm().apiKey(), System::getenv);
    }

    @Bean
    public LlmClient llmClient(LlmCredentialsProvider credentials, com.mathworksheet.usage.CostLog costs) {
        // 실제 호출마다 사용 요금을 기록한다(사용 요금 화면, 11-08)
        return new RecordingLlmClient(ClaudeLlmClient.create(credentials), costs);
    }
}
