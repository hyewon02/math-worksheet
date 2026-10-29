package com.mathworksheet.book;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.FileKind;
import com.mathworksheet.book.domain.ImportState;
import com.mathworksheet.book.domain.Publisher;
import com.mathworksheet.book.domain.RangeKind;
import com.mathworksheet.book.domain.Section;
import com.mathworksheet.book.domain.SectionKind;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.repository.BookImportRepository;
import com.mathworksheet.book.repository.PdfConversionRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.SectionRepository;
import com.mathworksheet.book.repository.UnitRangeRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.book.service.BookImportService;
import com.mathworksheet.book.service.BookImportService.RegisterCommand;
import com.mathworksheet.book.service.BookImportService.Upload;
import com.mathworksheet.pdf.TestPdfs;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.pdf.convert.PdfConverter;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.repository.ProblemRepository;

/** 책 등록: 올리기 → 단원 확인 → 변환(쪽마다 저장, 있는 쪽은 다시 안 함) → 구역 표 → 구역 확인(출판사 설정에 저장) */
@SpringBootTest
@Transactional
class BookImportFlowTest {

    /** 가짜 변환기: 쪽마다 구역 머리 하나와 번호 문제 둘을 돌려준다(진짜 Mathpix 호출 없음) */
    static final class FakeConverter implements PdfConverter {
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

    @TestConfiguration
    static class Fakes {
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

    @TempDir
    Path dir;

    @Autowired
    BookImportService service;

    @Autowired
    FakeConverter converter;

    @Autowired
    BookImportRepository imports;

    @Autowired
    UnitRepository units;

    @Autowired
    UnitRangeRepository ranges;

    @Autowired
    SectionRepository sections;

    @Autowired
    PdfConversionRepository conversions;

    @Autowired
    PublisherRepository publishers;

    @Autowired
    ProblemRepository problems;

    Long register() {
        TestPdfs problems = TestPdfs.create();
        // 글자가 20자 이상인 쪽이 있어야 글자 층이 있다고 본다(스캔본 거부 기준)
        problems.page().text("Unit V Plane figures and solid figures", 100, 100);
        problems.page().text("1 Find the angle of the polygon below", 100, 200).text("190", 40, 735);
        TestPdfs answers = TestPdfs.create();
        answers.page().text("Answers and explanations page 190", 100, 100);
        converter.converted.clear();
        converter.fail = false;
        return service.register(new RegisterCommand("샘플 수학 1", BookKind.TEXTBOOK, "테스트출판", 1, null), List.of(
                new Upload("05_평면도형.pdf", FileKind.PROBLEM, problems.save(dir.resolve("p.pdf")), null, null),
                new Upload("정답.pdf", FileKind.ANSWER, answers.save(dir.resolve("a.pdf")), null, null)));
    }

    @Test
    void 올리면_파일마다_단원을_추천하고_정답_파일을_모든_단원의_정답_쪽으로_잇는다() {
        Long bookId = register();

        List<Unit> list = units.findByBookIdOrderBySortOrderAsc(bookId);
        assertThat(list).extracting(Unit::getName).containsExactly("평면도형");
        assertThat(ranges.findByUnitIdOrderByIdAsc(list.get(0).getId())).extracting(r -> r.getKind() + ":" + r.getFromPage() + "-" + r.getToPage())
                .containsExactly(RangeKind.PROBLEM + ":1-2", RangeKind.ANSWER + ":1-1");
        assertThat(imports.findByBookId(bookId).orElseThrow().getState()).isEqualTo(ImportState.UNIT_CHECK);
        // 처음 보는 출판사는 기본 설정을 복사해 만든다
        assertThat(publishers.findByName("테스트출판")).map(Publisher::isBuiltIn).contains(false);
    }

    @Test
    void 단원을_확인하면_쪽마다_변환하고_구역_표를_만든다() {
        Long bookId = register();
        service.confirmUnits(bookId);

        assertThat(service.processNext()).isTrue();

        BookImport job = imports.findByBookId(bookId).orElseThrow();
        assertThat(job.getState()).isEqualTo(ImportState.SECTION_CHECK);
        assertThat(converter.converted).containsExactlyInAnyOrder(1, 2, 1);
        List<Section> table = sections.findByBookIdOrderByIdAsc(bookId);
        assertThat(table).extracting(Section::getName).containsExactly("개념 열기", "중단원 마무리");
        assertThat(table).extracting(Section::getKind).containsExactly(SectionKind.ACTIVITY, SectionKind.EXERCISE);
        assertThat(table).extracting(Section::isIncluded).containsExactly(false, true);
        assertThat(table.get(1).getProblemCount()).isEqualTo(2);
        assertThat(table.get(1).getExample()).isEqualTo("다음 값을 구하시오.");
    }

    @Test
    void 구역을_확인하면_고른_값이_출판사_설정에_저장되고_분석_단계로_간다() {
        Long bookId = register();
        service.confirmUnits(bookId);
        service.processNext();
        Section activity = sections.findByBookIdOrderByIdAsc(bookId).get(0);

        service.confirmSections(bookId, Map.of(activity.getId(), true));

        assertThat(imports.findByBookId(bookId).orElseThrow().getState()).isEqualTo(ImportState.ANALYZE);
        assertThat(publishers.findByName("테스트출판").orElseThrow().getSettings())
                .contains("\"개념열기\":true").contains("\"중단원마무리\":true");
    }

    @Test
    void 구역을_확인하면_분석해서_뽑기_구역의_문제만_저장하고_확인_필요_사유를_붙인다() {
        Long bookId = register();
        service.confirmUnits(bookId);
        service.processNext();
        service.confirmSections(bookId, Map.of());

        assertThat(service.processNext()).isTrue();

        BookImport job = imports.findByBookId(bookId).orElseThrow();
        assertThat(job.getState()).as(job.getError()).isEqualTo(ImportState.TYPE_CHECK);
        List<Problem> saved = problems.findByBookIdAndOriginProblemIdIsNull(bookId);
        // 1쪽 "개념 열기"(활동)는 빼고 2쪽 "중단원 마무리"의 두 문제만
        assertThat(saved).extracting(Problem::getBodyMarkdown).containsExactly("다음 값을 구하시오.", "다음 식을 계산하시오.");
        assertThat(saved).allSatisfy(p -> {
            assertThat(p.getSectionId()).isNotNull();
            assertThat(p.getUnitId()).isNotNull();
            assertThat(p.qualityReasonList()).contains("정답지에서 답을 못 찾음");
            // AI 분류: 표준 소단원·유형, 책 표시가 없어 난이도는 AI
            assertThat(p.getStandardUnitId()).isNotNull();
            assertThat(p.getTypeId()).isNotNull();
            assertThat(p.getDifficulty()).isEqualTo("중");
            assertThat(p.getDifficultySource()).isEqualTo("AI");
        });

        // 다시 분석해도 문제가 두 배가 되지 않는다
        job.setState(ImportState.ANALYZE);
        service.processNext();
        assertThat(problems.findByBookIdAndOriginProblemIdIsNull(bookId)).hasSize(2);
    }

    @Test
    void 변환이_세_번_실패하면_실패로_두고_다시_시도하면_남은_쪽부터_이어_간다() {
        Long bookId = register();
        service.confirmUnits(bookId);
        converter.fail = true;
        service.processNext();
        service.processNext();
        service.processNext();
        BookImport job = imports.findByBookId(bookId).orElseThrow();
        assertThat(job.getState()).isEqualTo(ImportState.FAILED);
        assertThat(job.getError()).contains("변환 서버 오류");

        converter.fail = false;
        service.retry(bookId);
        service.processNext();
        assertThat(imports.findByBookId(bookId).orElseThrow().getState()).isEqualTo(ImportState.SECTION_CHECK);
        // 다시 처리해도 이미 저장한 쪽은 변환하지 않는다
        int before = converter.calls.get();
        imports.findByBookId(bookId).orElseThrow().setState(ImportState.CONVERT);
        service.processNext();
        assertThat(converter.calls.get()).isEqualTo(before);
    }

    @Test
    void 글자_줄이_하나도_없는_스캔본은_받지_않는다() {
        TestPdfs scan = TestPdfs.create();
        scan.page().box(100, 100, 300, 200);
        Path file = scan.save(dir.resolve("scan.pdf"));
        assertThatThrownBy(() -> service.register(new RegisterCommand("스캔", BookKind.TEXTBOOK, null, 1, null),
                List.of(new Upload("scan.pdf", FileKind.PROBLEM, file, null, null)))).hasMessageContaining("스캔본");
    }

    @Test
    void 단계가_맞지_않으면_확인할_수_없다() {
        Long bookId = register();
        assertThatThrownBy(() -> service.confirmSections(bookId, Map.of())).hasMessageContaining("지금 단계");
    }
}
