package com.mathworksheet.pickai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.BookKind;
import com.mathworksheet.book.domain.FileKind;
import com.mathworksheet.book.domain.TextLayer;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.book.repository.BookRepository;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.service.SourceCrops;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

/** 뽑힌 문제 AI 작업: 가짜 LLM과 가짜 원본 그림으로(진짜 API 호출 없음) 할 일 고르기·반영·재사용·실패를 확인한다 */
// 문제 수를 세는 다른 테스트와 섞이지 않게 자기 DB를 쓴다(작업 스레드가 커밋하므로 테스트 트랜잭션으로 되돌릴 수 없다)
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:pickai;DB_CLOSE_DELAY=-1")
@Import(PickedAiJobsTest.Fakes.class)
class PickedAiJobsTest {

    static final class Script {
        static volatile String solved = "5";
        static volatile boolean same = true;
        static volatile boolean summaryFails;
        static final AtomicInteger summaries = new AtomicInteger();
        static final AtomicInteger solves = new AtomicInteger();
        static final AtomicInteger checks = new AtomicInteger();
        static volatile int solveImages = -1;
        static volatile int checkImages = -1;
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        LlmClient fakeLlm() {
            ObjectMapper json = new ObjectMapper();
            return r -> {
                String out = switch (r.purpose()) {
                    case SUMMARY -> {
                        Script.summaries.incrementAndGet();
                        if (Script.summaryFails) {
                            throw new LlmException("가짜 실패");
                        }
                        yield "{\"summary\":\"3+2=5이므로 답은 5이다.\",\"rubric\":\"\"}";
                    }
                    case SOLVE -> {
                        Script.solves.incrementAndGet();
                        Script.solveImages = r.images().size();
                        yield "{\"work\":\"3+2\",\"answers\":[\"" + Script.solved + "\"],\"choiceAnswer\":0}";
                    }
                    case BODY_CHECK -> {
                        Script.checks.incrementAndGet();
                        Script.checkImages = r.images().size();
                        yield Script.same ? "{\"same\":true,\"diffs\":[]}"
                                : "{\"same\":false,\"diffs\":[{\"original\":\"내각의 크기\",\"stored\":\"내각의 크기느\",\"kind\":\"바뀜\"}]}";
                    }
                    default -> throw new IllegalStateException("이 테스트에서 부르지 않는 용도: " + r.purpose());
                };
                try {
                    return new LlmClient.Response(json.readTree(out), r.model(), 100, 100, 1, false);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
        }

        /** 원본 PDF 없이: 문제 부분 그림 대신 가짜 바이트 */
        @Bean
        @Primary
        SourceCrops fakeCrops() {
            return new SourceCrops(null, null, null) {
                @Override
                public byte[] crop(Long fileId, int filePage, String text) {
                    return new byte[] {1, 2, 3};
                }
            };
        }
    }

    @Autowired
    PickedAiJobs jobs;

    @Autowired
    ProblemRepository problems;

    @Autowired
    BookRepository books;

    @Autowired
    BookFileRepository files;

    @Autowired
    PublisherRepository publishers;

    @Autowired
    ImageStorage storage;

    @Autowired
    TransactionTemplate tx;

    private Long fileId;
    private String tag;

    @BeforeEach
    void reset() {
        Script.solved = "5";
        Script.same = true;
        Script.summaryFails = false;
        Script.summaries.set(0);
        Script.solves.set(0);
        Script.checks.set(0);
        Script.solveImages = -1;
        Script.checkImages = -1;
        // 실행마다 다른 글: AI 저장본이 실행 사이에 남아 있어도 이전 답을 다시 쓰지 않게
        tag = "#" + System.nanoTime();
        Long publisher = publishers.findByName("기본 설정").orElseThrow().getId();
        Book book = books.save(new Book("교과서" + tag, BookKind.TEXTBOOK, publisher, 1, null, TextLayer.OK));
        fileId = files.save(new BookFile(book.getId(), FileKind.PROBLEM, "a.pdf", "a.pdf", "sha" + tag, 0, 3, null, null)).getId();
    }

    private Problem picked(String body) {
        Problem p = new Problem(ProblemType.SHORT, body + tag, "교과서", "중1", 10, "3");
        p.enterAnswer("5");
        p.setExplanationSource("3과 2를 더하면 5이다.\n따라서 답은 5이다.");
        p.addRegion(fileId, 1, 10, 0, 0, 0, 0);
        return problems.saveAndFlush(p);
    }

    private PickedAiJobs.JobView await(PickedAiJobs.JobView started) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            PickedAiJobs.JobView v = jobs.view(started.id());
            if (!"RUNNING".equals(v.state())) {
                return v;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("AI 확인 작업이 끝나지 않음");
    }

    private Problem reload(Long id) {
        return tx.execute(s -> {
            Problem p = problems.findById(id).orElseThrow();
            p.getFigures().size();
            return p;
        });
    }

    @Test
    void 뽑힌_문제는_요약_풀이_본문_대조를_한_번씩_하고_다시_뽑히면_부르지_않는다() throws Exception {
        Problem p = picked("3에 2를 더한 값을 구하시오.");

        PickedAiJobs.JobView done = await(jobs.start(List.of(p.getId())));

        assertThat(done.state()).isEqualTo("DONE");
        assertThat(done.total()).isEqualTo(1);
        assertThat(done.flagged()).isEmpty();
        Problem after = reload(p.getId());
        assertThat(after.getExplanationSummary()).contains("답은 5");
        assertThat(after.hasAiLog("SOLVE")).isTrue();
        assertThat(after.hasAiLog("BODY_CHECK")).isTrue();
        assertThat(after.getBodyCheckedAt()).isNotNull();
        assertThat(after.qualityReasonList()).isEmpty();
        assertThat(Script.checkImages).isEqualTo(1);

        PickedAiJobs.JobView again = await(jobs.start(List.of(p.getId())));

        assertThat(again.total()).isZero();
        assertThat(Script.summaries.get()).isEqualTo(1);
        assertThat(Script.solves.get()).isEqualTo(1);
        assertThat(Script.checks.get()).isEqualTo(1);
    }

    @Test
    void 본문이_원본과_다르다는_AI_답은_확인_필요만_붙이고_본문은_그대로_둔다() throws Exception {
        Script.same = false;
        Problem p = picked("정오각형의 한 내각의 크기느?");

        PickedAiJobs.JobView done = await(jobs.start(List.of(p.getId())));

        assertThat(done.flagged()).containsExactly(p.getId());
        Problem after = reload(p.getId());
        assertThat(after.getBodyMarkdown()).isEqualTo("정오각형의 한 내각의 크기느?" + tag);
        assertThat(after.qualityReasonList()).anyMatch(r -> r.startsWith("본문이 원본과 다를 수 있음(AI 바뀜: 원본 '내각의 크기'"));
    }

    @Test
    void 그림_문제도_그림을_함께_보내_풀고_정답지_답과_다르면_확인_필요() throws Exception {
        Script.solved = "6";
        Problem p = picked("[그림:pick" + System.nanoTime() + "]\n그림에서 x의 값을 구하시오.");
        String marker = p.getBodyMarkdown().substring(4, p.getBodyMarkdown().indexOf(']'));
        String path = storage.saveFigure(marker, new ByteArrayInputStream(new byte[] {9, 9}));
        tx.executeWithoutResult(s -> {
            Problem q = problems.findById(p.getId()).orElseThrow();
            q.addFigure(marker, path, 50);
        });

        PickedAiJobs.JobView done = await(jobs.start(List.of(p.getId())));

        assertThat(Script.solveImages).isEqualTo(1);
        assertThat(done.flagged()).containsExactly(p.getId());
        assertThat(reload(p.getId()).qualityReasonList()).contains("정답지 답과 AI 풀이가 다름(정답 확인)");
    }

    @Test
    void 등록_때_만든_요약과_풀이가_있으면_본문_대조만_한다() throws Exception {
        Problem p = picked("3에 2를 더한 값을 구하시오.(등록 때 처리)");
        tx.executeWithoutResult(s -> {
            Problem q = problems.findById(p.getId()).orElseThrow();
            q.setExplanationSummary("등록 때 만든 요약");
            q.appendAiLog("2026-10-29T10:00 SOLVE 같음: 5");
        });

        await(jobs.start(List.of(p.getId())));

        assertThat(Script.summaries.get()).isZero();
        assertThat(Script.solves.get()).isZero();
        assertThat(Script.checks.get()).isEqualTo(1);
        assertThat(reload(p.getId()).getExplanationSummary()).isEqualTo("등록 때 만든 요약");
    }

    @Test
    void 변형_문제와_원본_위치가_없는_문제는_할_일이_없다() throws Exception {
        Problem origin = picked("3에 2를 더한 값을 구하시오.(원본)");
        Problem variant = tx.execute(s -> {
            Problem v = problems.findById(origin.getId()).orElseThrow().aiVariant("4에 2를 더한 값을 구하시오." + tag, List.of());
            return problems.save(v);
        });
        Problem noSource = new Problem(ProblemType.SHORT, "직접 입력한 문제" + tag, "교과서", "중1", 10, "4");
        problems.saveAndFlush(noSource);

        PickedAiJobs.JobView v = await(jobs.start(List.of(variant.getId(), noSource.getId())));

        assertThat(v.total()).isZero();
        assertThat(Script.checks.get() + Script.solves.get() + Script.summaries.get()).isZero();
    }

    @Test
    void 요약이_실패하면_확인_필요를_붙이고_답지_해설은_정답지_풀이_앞부분을_쓴다() throws Exception {
        Script.summaryFails = true;
        Problem p = picked("3에 2를 더한 값을 구하시오.(요약 실패)");

        PickedAiJobs.JobView done = await(jobs.start(List.of(p.getId())));

        assertThat(done.flagged()).containsExactly(p.getId());
        Problem after = reload(p.getId());
        assertThat(after.getExplanationSummary()).isNull();
        assertThat(after.qualityReasonList()).anyMatch(r -> r.startsWith("AI 확인 실패: 해설 요약"));
        // 풀이·대조는 따로 끝났으므로 다음에는 요약만 다시 한다
        assertThat(after.hasAiLog("SOLVE")).isTrue();
        assertThat(after.getBodyCheckedAt()).isNotNull();
        assertThat(com.mathworksheet.worksheet.service.SnapshotFactory.explanation(after))
                .isEqualTo("3과 2를 더하면 5이다.\n따라서 답은 5이다.");
    }
}
