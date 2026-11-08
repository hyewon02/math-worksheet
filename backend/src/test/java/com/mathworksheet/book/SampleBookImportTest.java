package com.mathworksheet.book;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.book.domain.BookImport;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.FileKind;
import com.mathworksheet.book.domain.ImportState;
import com.mathworksheet.book.domain.RangeKind;
import com.mathworksheet.book.domain.Section;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitRange;
import com.mathworksheet.book.repository.BookImportRepository;
import com.mathworksheet.book.repository.SectionRepository;
import com.mathworksheet.book.repository.UnitRangeRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.book.service.BookImportService;
import com.mathworksheet.book.service.BookImportService.RegisterCommand;
import com.mathworksheet.book.service.BookImportService.Upload;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.repository.ProblemRepository;

/**
 * 실제 샘플(교과서 한 단원, git 제외)로 등록 흐름을 끝까지: 저장해 둔 변환 결과만 재생한다(Mathpix 호출 없음, 비용 0).
 * 샘플 파일 위치는 git에서 뺀 {@code samples/sample-book.properties}의 {@code problems}·{@code answers}에 적는다
 * (공개 저장소에 출판사 이름이 남지 않게, 6-0). 그 파일·샘플·저장본이 없으면 건너뛴다.
 * 정답지는 저장본이 있는 쪽(22~27, 35~36)만 단원 표에서 고른 것으로 한다.
 */
@SpringBootTest(properties = {"app.pdf.converter=replay", "app.pdf.replay-dir=../output/pdf-eval/cache"})
@Transactional
class SampleBookImportTest {

    static final Path SETTINGS = Path.of("../samples/sample-book.properties");
    static final Path PROBLEMS = sample("problems");
    static final Path ANSWERS = sample("answers");

    /** 샘플 위치(git 제외 설정 파일). 없으면 없는 경로를 돌려 테스트를 건너뛰게 한다 */
    static Path sample(String key) {
        java.util.Properties p = new java.util.Properties();
        try (var in = Files.newBufferedReader(SETTINGS, java.nio.charset.StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (java.io.IOException e) {
            return Path.of("../samples/없음");
        }
        return Path.of(p.getProperty(key, "../samples/없음"));
    }

    @Autowired
    BookImportService service;

    @Autowired
    BookImportRepository imports;

    @Autowired
    UnitRepository units;

    @Autowired
    UnitRangeRepository ranges;

    @Autowired
    SectionRepository sections;

    @Autowired
    ProblemRepository problems;

    @Autowired
    com.mathworksheet.book.repository.PdfConversionRepository conversions;

    @Test
    void 샘플_교과서_한_단원을_저장본으로_등록하면_문제와_정답이_들어간다() {
        assumeTrue(Files.exists(PROBLEMS) && Files.exists(ANSWERS) && Files.isDirectory(Path.of("../output/pdf-eval/cache")),
                "샘플 PDF·변환 저장본이 없어 건너뜀");
        Long bookId = service.register(new RegisterCommand("샘플 수학 1", BookKind.TEXTBOOK, "샘플 출판사", 1, null), List.of(
                new Upload(PROBLEMS.getFileName().toString(), FileKind.PROBLEM, PROBLEMS, null, null),
                new Upload(ANSWERS.getFileName().toString(), FileKind.ANSWER, ANSWERS, null, null)));
        // 단원 표 고치기(선생님): 정답 쪽은 이 단원의 정답이 있는 22~27, 35~36쪽만
        Unit unit = units.findByBookIdOrderBySortOrderAsc(bookId).getFirst();
        UnitRange answer = ranges.findByUnitIdOrderByIdAsc(unit.getId()).stream()
                .filter(r -> r.getKind() == RangeKind.ANSWER).findFirst().orElseThrow();
        answer.setFromPage(22);
        answer.setToPage(27);
        ranges.save(new UnitRange(unit.getId(), answer.getBookFileId(), RangeKind.ANSWER, 35, 36));

        service.confirmUnits(bookId);
        service.processNext();
        BookImport job = imports.findByBookId(bookId).orElseThrow();
        assertThat(job.getState()).as(job.getError()).isEqualTo(ImportState.SECTION_CHECK);
        List<Section> table = sections.findByBookIdOrderByIdAsc(bookId);
        System.out.println("구역 표:");
        table.forEach(s -> System.out.printf("  %s %s 뽑기=%s 문제 %d · %s%n", s.getName(), s.getKind(), s.isIncluded(),
                s.getProblemCount(), s.getExample()));

        service.confirmSections(bookId, Map.of());
        service.processNext();
        job = imports.findByBookId(bookId).orElseThrow();
        assertThat(job.getState()).as(job.getError()).isEqualTo(ImportState.TYPE_CHECK);

        List<Problem> saved = problems.findByBookIdAndOriginProblemIdIsNull(bookId);
        long withAnswer = saved.stream().filter(p -> p.getAnswer() != null).count();
        long check = saved.stream().filter(p -> !p.qualityReasonList().isEmpty()).count();
        long figures = saved.stream().mapToLong(p -> p.getFigures().size()).sum();
        System.out.printf("문제 %d개, 정답 있음 %d, 확인 필요 %d, 그림 %d, 상태: %s%n", saved.size(), withAnswer, check, figures,
                job.getDetail());
        // 1단계 측정: 이 샘플 85문제, 정답지 답 찾음 85, 규칙 추출 55
        assertThat(saved.size()).isBetween(80, 90);
        assertThat(withAnswer).isGreaterThanOrEqualTo(50);
        assertThat(figures).isGreaterThan(50);
        // 고치기 창의 정답지 쪽(11-07): 정답지 답과 짝지은 문제는 정답 파일 쪽 위치가 있다
        long withAnswerPage = saved.stream().filter(p -> p.getAnswerFileId() != null && p.getAnswerFilePage() != null).count();
        assertThat(withAnswerPage).isGreaterThanOrEqualTo(withAnswer);

        // 본문 불변(절대 원칙 1): 저장한 본문(그림 표시 제외)이 그 파일 변환 원문 줄을 이은 것의 연속된 일부
        StringBuilder source = new StringBuilder();
        Long problemFile = ranges.findByUnitIdOrderByIdAsc(unit.getId()).getFirst().getBookFileId();
        conversions.findByBookFileIdOrderByFilePageAsc(problemFile)
                .forEach(c -> com.mathworksheet.pdf.layout.MathpixPage.parse(c.getLinesJson()).lines()
                        .forEach(l -> source.append(l.text().replaceAll("\\s+", ""))));
        // 보기를 나눈 문제는 보기 칸 글자도 원문의 일부여야 한다
        long split = saved.stream().filter(p -> !p.getChoices().isEmpty()).count();
        System.out.printf("보기를 나눈 문제 %d개, 못 나눔 %d개%n", split,
                saved.stream().filter(p -> p.qualityReasonList().contains("보기를 나누지 못함")).count());
        List<String> changed = saved.stream()
                .flatMap(p -> java.util.stream.Stream.concat(java.util.Arrays.stream(p.getBodyMarkdown().split("\n")),
                        p.getChoices().stream().flatMap(c -> java.util.Arrays.stream(c.getContentMarkdown().split("\n")))))
                .map(line -> line.replaceAll("\\[그림:[^\\]]+]", "").replaceAll("\\s+", ""))
                .filter(line -> !line.isEmpty() && !source.toString().contains(line)).toList();
        assertThat(changed).as("원문과 다른 본문 줄").isEmpty();
    }
}
