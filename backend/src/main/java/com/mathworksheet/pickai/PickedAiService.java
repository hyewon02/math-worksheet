package com.mathworksheet.pickai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.LlmBudgetException;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.book.service.SourceCrops;
import com.mathworksheet.problem.domain.Figure;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemRegion;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.SourceKind;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

/**
 * 뽑힌 문제 AI 작업(설계서 5장 B, 11-03 결정, 11-07 구현): 시험지에 처음 뽑힌 원본 문제만 해설 요약·독립 풀이(그림 포함)·본문 대조를 한다.
 * 이미 한 것은 건너뛴다(등록 때 만든 요약·풀이 포함). 결과는 확인 필요와 AI 기록으로만 남기고 본문·보기·정답지 정답은 바꾸지 않는다(절대 원칙 1·2).
 * DB 읽기·쓰기만 트랜잭션으로 하고 AI 호출은 그 밖에서 한다.
 */
@Service
public class PickedAiService {

    private static final Pattern FIGURE_MARKER = Pattern.compile("\\[그림:([^\\]]+)]");

    private final ProblemRepository problems;
    private final ImageStorage storage;
    private final SourceCrops crops;

    public PickedAiService(ProblemRepository problems, ImageStorage storage, SourceCrops crops) {
        this.problems = problems;
        this.storage = storage;
        this.crops = crops;
    }

    /** 문제 하나에 할 일. 원본 그림은 AI를 부르기 직전에 그린다 */
    public record Work(long id, String number, AiTasks.ProblemInput input, boolean summarize, boolean solve, boolean check,
                       List<byte[]> figures, String checkText, List<byte[]> sourceImages) {

        public boolean any() {
            return summarize || solve || check;
        }
    }

    /** AI 결과(DB 없음). error는 실패한 부분의 사유 */
    public record Result(AiTasks.Summary summary, AiTasks.Solved solved, AiTasks.BodyCheck check, List<String> errors) {
    }

    /** 할 일이 남은 원본 문제만(변형·선생님이 만든 문제는 이미 검산했거나 원본이 없다) */
    @Transactional(readOnly = true)
    public List<Long> pending(Collection<Long> ids) {
        return problems.findAllById(ids).stream().filter(p -> todo(p).any()).map(Problem::getId).toList();
    }

    @Transactional(readOnly = true)
    public Work load(long id) {
        Problem p = problems.findById(id).orElse(null);
        if (p == null) {
            return null;
        }
        Todo t = todo(p);
        int sub = p.getAnswer() == null ? 1 : Math.max(1, AnswerCompare.parts(p.getAnswer()).size());
        AiTasks.ProblemInput input = new AiTasks.ProblemInput(String.valueOf(p.getId()), p.textWithChoices(), p.getAnswer(),
                p.getExplanationSource(), p.isEssay(), p.getType() == ProblemType.CHOICE, sub, p.getRubric());
        List<byte[]> figures = t.solve ? figures(p) : List.of();
        List<byte[]> images = new ArrayList<>();
        if (t.check) {
            for (ProblemRegion r : sourceRegions(p)) {
                byte[] png = crops.crop(r.getBookFileId(), r.getFilePage(), p.textWithChoices());
                if (png != null) {
                    images.add(png);
                }
            }
        }
        String display = p.displayMarkdown() != null ? p.displayMarkdown() : p.getBodyMarkdown();
        StringBuilder checkText = new StringBuilder(display);
        p.getChoices().forEach(c -> checkText.append("\n(").append(c.getNumber()).append(") ").append(c.getContentMarkdown()));
        return new Work(p.getId(), p.getOriginalNumber(), input, t.summarize, t.solve, t.check && !images.isEmpty(),
                figures, checkText.toString(), List.copyOf(images));
    }

    /** 작업 스레드: AI만 부른다. 한 부분이 실패해도 나머지는 한다. 비용 상한은 그대로 던져 작업 전체를 멈춘다 */
    public static Result compute(AiTasks ai, Work w, String checkModel) {
        AiTasks.Summary summary = null;
        AiTasks.Solved solved = null;
        AiTasks.BodyCheck check = null;
        List<String> errors = new ArrayList<>();
        if (w.summarize()) {
            try {
                summary = ai.summarize(w.input());
                if (summary.metaTalk()) {
                    summary = ai.summarize(w.input(), 2);
                }
            } catch (LlmBudgetException e) {
                throw e;
            } catch (LlmException e) {
                errors.add("해설 요약: " + e.getMessage());
            }
        }
        if (w.solve()) {
            try {
                solved = ai.solve(w.input().body(), List.of(), w.input().subQuestions(), w.figures());
            } catch (LlmBudgetException e) {
                throw e;
            } catch (LlmException e) {
                errors.add("독립 풀이: " + e.getMessage());
            }
        }
        if (w.check()) {
            try {
                check = ai.bodyCheck(w.number(), w.checkText(), w.sourceImages(), checkModel);
            } catch (LlmBudgetException e) {
                throw e;
            } catch (LlmException e) {
                errors.add("본문 대조: " + e.getMessage());
            }
        }
        return new Result(summary, solved, check, List.copyOf(errors));
    }

    /** @return 확인 필요가 새로 붙었는지 */
    @Transactional
    public boolean apply(long id, Result r, String checkModel) {
        Problem p = problems.findById(id).orElse(null);
        if (p == null) {
            return false;
        }
        int before = p.qualityReasonList().size();
        if (r.summary() != null) {
            AiResults.applySummary(p, r.summary());
        }
        if (r.solved() != null && p.getAnswer() != null) {
            AiResults.applySolved(p, r.solved());
        }
        if (r.check() != null) {
            AiResults.applyBodyCheck(p, r.check(), checkModel);
            p.markBodyChecked(LocalDateTime.now().withNano(0));
        }
        if (!r.errors().isEmpty()) {
            p.flag("AI 확인 실패: " + AiResults.cut(String.join(" / ", r.errors()), 80));
        }
        return p.qualityReasonList().size() > before;
    }

    private record Todo(boolean summarize, boolean solve, boolean check) {

        boolean any() {
            return summarize || solve || check;
        }
    }

    private Todo todo(Problem p) {
        if (p.getSourceKind() != SourceKind.ORIGINAL || p.getOriginProblemId() != null) {
            return new Todo(false, false, false);
        }
        boolean summarize = p.getExplanationSummary() == null && p.getExplanationSource() != null;
        boolean solve = p.getAnswer() != null && !p.hasAiLog("SOLVE");
        boolean check = p.getBodyCheckedAt() == null && !sourceRegions(p).isEmpty();
        return new Todo(summarize, solve, check);
    }

    private static List<ProblemRegion> sourceRegions(Problem p) {
        return p.getRegions().stream().filter(r -> r.getBookFileId() != null && r.getFilePage() != null).toList();
    }

    /** 본문 [그림:…] 순서의 그림(독립 풀이에 함께 보낸다) */
    private List<byte[]> figures(Problem p) {
        Map<String, Figure> byMarker = new HashMap<>();
        p.getFigures().forEach(f -> byMarker.put(f.getMarker(), f));
        List<byte[]> out = new ArrayList<>();
        Matcher m = FIGURE_MARKER.matcher(p.getBodyMarkdown());
        while (m.find()) {
            Figure f = byMarker.get(m.group(1));
            if (f != null) {
                try {
                    out.add(Files.readAllBytes(storage.resolve(f.getFilePath())));
                } catch (IOException e) {
                    throw new UncheckedIOException("그림을 읽을 수 없습니다: " + f.getMarker(), e);
                }
            }
        }
        return out;
    }
}
