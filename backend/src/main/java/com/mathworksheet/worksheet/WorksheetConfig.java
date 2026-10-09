package com.mathworksheet.worksheet;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.mathworksheet.config.AppPaths;
import com.mathworksheet.config.AppProperties;
import com.mathworksheet.worksheet.docx.PlaceholderFiller;
import com.mathworksheet.worksheet.docx.TemplateInspector;
import com.mathworksheet.worksheet.pandoc.PandocRunner;
import com.mathworksheet.worksheet.verify.RoundtripVerifier;

/**
 * Word 생성 부품을 Spring 빈으로 묶는다. 부품 자체는 Spring에 의존하지 않아 CLI·단위 테스트에서도 그대로 쓴다.
 */
@Configuration
public class WorksheetConfig {

    @Bean
    PandocRunner pandocRunner(AppProperties properties) {
        AppProperties.Pandoc pandoc = properties.pandoc();
        return new PandocRunner(pandoc.path(), pandoc.timeout());
    }

    @Bean
    PlaceholderFiller placeholderFiller() {
        return new PlaceholderFiller();
    }

    @Bean
    TemplateInspector templateInspector() {
        return new TemplateInspector();
    }

    /** Lua 필터(표 변환, 문제지 서식)는 jar 안에 들어 있어 pandoc이 읽을 수 있도록 작업 폴더에 꺼내 둔다 */
    @Bean
    LuaFilters luaFilters(AppPaths paths) {
        return LuaFilters.extract(paths.work().resolve("filters"));
    }

    /** 원고 쪽도 문제지와 같은 표 변환 필터를 거쳐 같은 것끼리 비교한다 */
    @Bean
    RoundtripVerifier roundtripVerifier(PandocRunner pandocRunner, LuaFilters filters) {
        return new RoundtripVerifier(pandocRunner, filters.tables());
    }

    @Bean
    WorksheetRenderer worksheetRenderer(PandocRunner pandocRunner, PlaceholderFiller filler, LuaFilters filters) {
        return new WorksheetRenderer(pandocRunner, filler, filters);
    }
}
