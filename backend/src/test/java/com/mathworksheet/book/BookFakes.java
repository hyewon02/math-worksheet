package com.mathworksheet.book;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.pdf.convert.PdfConverter;

/** 책 등록 테스트의 가짜 변환기·가짜 LLM(진짜 Mathpix·LLM 호출 없음) */
@TestConfiguration
public class BookFakes {

    /** 가짜 변환기: 쪽마다 구역 머리 하나와 번호 문제 둘을 돌려준다(진짜 Mathpix 호출 없음) */
    public static final class FakeConverter implements PdfConverter {
        final AtomicInteger calls = new AtomicInteger();
        final List<Integer> converted = new ArrayList<>();
        volatile boolean fail;

        @Override
        public Result convert(Path pdf, SortedSet<Integer> pages) {
            if (fail) {
                throw new IllegalStateException("변환 서버 오류(가짜)");
            }
            calls.incrementAndGet();
            converted.addAll(pages);
            Map<Integer, String> out = new LinkedHashMap<>();
            for (int p : pages) {
                String header = p == 1 ? "개념 열기" : "중단원 마무리";
                out.put(p, """
                        {"page":%d,"page_width":2000,"page_height":2600,"lines":[
                         {"id":"h","type":"section_header","text":"%s","region":{"top_left_x":200,"top_left_y":300,"width":600,"height":45},"column":0,"font_size":50},
                         {"id":"a","type":"text","text":"%d 다음 값을 구하시오.","region":{"top_left_x":200,"top_left_y":400,"width":600,"height":45},"column":1,"font_size":28},
                         {"id":"b","type":"text","text":"%d 다음 식을 계산하시오.","region":{"top_left_x":200,"top_left_y":500,"width":600,"height":45},"column":1,"font_size":28}
                        ]}""".formatted(p, header, 1, 2));
            }
            return new Result(out, "", "completed", pages.size());
        }
    }

    @Bean
    @Primary
    FakeConverter fakeConverter() {
        return new FakeConverter();
    }

    /** 가짜 LLM: 용도마다 정해 둔 답(진짜 API 호출 없음) */
    @Bean
    @Primary
    LlmClient fakeLlm() {
        return r -> {
            String json = switch (r.purpose()) {
                case UNIT_TYPES -> "{\"types\":[{\"subUnit\":\"다각형\",\"name\":\"다각형의 대각선\",\"description\":\"대각선 개수\"}]}";
                case CLASSIFY -> "{\"subUnit\":\"다각형\",\"type\":\"다각형의 대각선\",\"newType\":false,\"difficulty\":\"중\",\"simple\":false,\"reason\":\"-\"}";
                default -> throw new IllegalStateException("이 테스트에서 부르지 않는 용도: " + r.purpose());
            };
            try {
                return new LlmClient.Response(new com.fasterxml.jackson.databind.ObjectMapper().readTree(json), r.model(), 10, 10, 1, false);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }
}
