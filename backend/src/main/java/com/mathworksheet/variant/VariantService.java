package com.mathworksheet.variant;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmBudgetException;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.book.domain.SolvingType;
import com.mathworksheet.book.repository.SolvingTypeRepository;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Figure;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.domain.SourceKind;
import com.mathworksheet.problem.quality.TrialConverter;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.ProblemLifecycleService;
import com.mathworksheet.storage.ImageStorage;
import com.mathworksheet.worksheet.pandoc.PandocException;
import com.mathworksheet.worksheet.service.SnapshotFactory;

/**
 * AI 변형 문제(설계서 5장 B "변형 문제 생성"). LLM은 변형 생성과 독립 풀이에만 쓴다(절대 원칙 2).
 * <ol>
 *   <li>{@link #load}: 원본 문제를 AI 입력으로(DB, 트랜잭션 안)</li>
 *   <li>{@link #generate}: 변형 생성 → 규칙 검사 → 정답을 보여 주지 않은 독립 풀이 → 수식 값 비교. 떨어지면 이유를 알려 주고
 *       다시(최대 3번). DB를 만지지 않아 여러 개를 동시에 돌린다</li>
 *   <li>{@link #save}: 통과한 변형을 AI_VARIANT로 저장(원본 연결, 사용 모델·검산 결과 기록), Word 수식 시험 변환</li>
 * </ol>
 * 검산을 통과한 변형은 확인 필요 없이 쓰고(14장 2단계 결정), 다음 시험지에서 먼저 다시 쓴다.
 */
@Service
public class VariantService {

    private static final Logger log = LoggerFactory.getLogger(VariantService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern FIGURE_MARKER = Pattern.compile("\\[그림:([^\\]]+)]");
    static final int MAX_ATTEMPTS = 3;
    static final String CIRCLED = "①②③④⑤";

    private final ProblemRepository problems;
    private final SolvingTypeRepository types;
    private final ImageStorage storage;
    private final ProblemLifecycleService lifecycle;
    private final TrialConverter trial;
    private final SnapshotFactory snapshots;
    private final FigureTemplateBridge templates;

    public VariantService(ProblemRepository problems, SolvingTypeRepository types, ImageStorage storage,
                          ProblemLifecycleService lifecycle, TrialConverter trial, SnapshotFactory snapshots,
                          FigureTemplateBridge templates) {
        this.problems = problems;
        this.types = types;
        this.storage = storage;
        this.lifecycle = lifecycle;
        this.trial = trial;
        this.snapshots = snapshots;
        this.templates = templates;
    }

    /** 변형을 만들 원본 문제의 AI 입력. figures는 본문 [그림:…] 순서의 PNG */
    public record Source(long originId, AiTasks.ProblemInput input, String typeName, List<String> figureMarkers,
                         List<byte[]> figures, boolean choice) {
    }

    /** 검산을 통과한 변형(저장 전). failure가 있으면 만들지 못함 */
    public record Generated(AiTasks.SheetVariant variant, String answer, String check, int attempts, String failure) {

        public boolean ok() {
            return failure == null;
        }
    }

    // ---------- 1. 원본 읽기 ----------

    @Transactional(readOnly = true)
    public Source load(long originId) {
        Problem p = problems.findById(originId).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
        if (p.getAnswer() == null) {
            throw ApiException.badRequest("정답이 없는 문제는 변형할 수 없습니다.");
        }
        String typeName = p.getTypeId() == null ? "(유형 미분류)"
                : types.findById(p.getTypeId()).map(SolvingType::getName).orElse("(유형 미분류)");
        int sub = Math.max(1, AnswerCompare.parts(p.getAnswer()).size());
        AiTasks.ProblemInput input = new AiTasks.ProblemInput(String.valueOf(p.getId()), p.textWithChoices(), p.getAnswer(),
                p.getExplanationSummary(), p.isEssay(), p.getType() == ProblemType.CHOICE, sub, p.getRubric());
        List<String> markers = new ArrayList<>();
        List<byte[]> figures = new ArrayList<>();
        Map<String, Figure> byMarker = new HashMap<>();
        p.getFigures().forEach(f -> byMarker.put(f.getMarker(), f));
        Matcher m = FIGURE_MARKER.matcher(p.getBodyMarkdown());
        while (m.find()) {
            Figure f = byMarker.get(m.group(1));
            if (f != null) {
                markers.add(f.getMarker());
                figures.add(read(storage.resolve(f.getFilePath())));
            }
        }
        return new Source(p.getId(), input, typeName, markers, figures, p.getType() == ProblemType.CHOICE);
    }

    // ---------- 2. 만들기·검산(DB 없음, 동시에 돌린다) ----------

    /** @param avoid 이 원본으로 이미 만든 변형 본문(같은 변형이 나오지 않게) */
    public Generated generate(AiTasks ai, Source s, List<String> avoid) {
        String feedback = null;
        String lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            AiTasks.SheetVariant v;
            try {
                // 그림 틀 설명은 길다(입력 약 9천 토큰): 그림이 있는 문제에만 보낸다
                String catalog = s.figures().isEmpty() ? "" : templates.catalogText();
                v = ai.sheetVariant(s.input(), s.typeName(), s.figures(), catalog, avoid, attempt, feedback);
            } catch (LlmBudgetException e) {
                throw e;
            } catch (LlmException e) {
                lastFailure = "AI 답을 받지 못함: " + e.getMessage();
                feedback = "형식에 맞는 JSON으로 다시 낸다";
                continue;
            }
            if (v.impossible()) {
                return new Generated(v, null, null, attempt, "그림 속 숫자를 바꿔야 하는데 맞는 그림 틀이 없어 변형할 수 없음");
            }
            if (!s.figures().isEmpty() && "none".equals(v.figureMode())) {
                feedback = "원문에 그림이 있는데 figureMode가 none이다. reuse·template·impossible 중에서 고른다";
                lastFailure = feedback;
                continue;
            }
            if ("template".equals(v.figureMode())) {
                // 검산(비용) 전에 그림마다 그려 본다: 없는 틀이거나 값이 틀리면 이유를 알려 주고 다시
                String wrong = null;
                for (int i = 0; i < v.templates().size() && wrong == null; i++) {
                    AiTasks.TemplateFigure t = v.templates().get(i);
                    if (!templates.available(t.name())) {
                        wrong = (i + 1) + "번째 그림: 그림 틀 '" + t.name() + "'은 없다. 목록에 있는 틀만 쓰거나 impossible을 고른다";
                    } else {
                        String why = templates.check(t.name(), t.params());
                        wrong = why == null ? null : (i + 1) + "번째 그림(" + t.name() + ") 값이 틀렸다: " + why;
                    }
                }
                if (wrong != null) {
                    feedback = "그림 틀 값이 틀렸다 — " + wrong;
                    lastFailure = feedback;
                    continue;
                }
            }
            if (!v.problems().isEmpty()) {
                feedback = String.join(", ", v.problems());
                lastFailure = "규칙 검사: " + feedback;
                continue;
            }
            String answer = answerOf(v, s.choice());
            AiTasks.Solved solved;
            try {
                // 학생이 볼 그림을 검산자도 본다(그림 속 값이 본문·정답과 맞는지까지 확인된다)
                solved = ai.solve(v.body(), v.choices(), s.input().subQuestions(), figuresForSolving(v, s));
            } catch (LlmBudgetException e) {
                throw e;
            } catch (LlmException e) {
                lastFailure = "독립 풀이를 받지 못함: " + e.getMessage();
                continue;
            }
            boolean same;
            String detail;
            if (s.choice()) {
                same = solved.choiceAnswer() == v.choiceAnswer();
                detail = "보기 번호 " + v.choiceAnswer() + " / 독립 풀이 " + solved.choiceAnswer();
                // 정답 보기의 값도 맞아야 한다(설계서 5장 B 4)
                if (same && !v.answers().isEmpty() && !solved.answers().isEmpty()) {
                    AnswerCompare.Verdict value = AnswerCompare.compare(v.answers().getFirst(), solved.answers().getFirst());
                    if (!value.same() && !CIRCLED.contains(solved.answers().getFirst().strip())) {
                        same = false;
                        detail += ", 값 다름: " + value.reason();
                    }
                }
            } else {
                AnswerCompare.Verdict verdict = AnswerCompare.compare(v.joinedAnswer(), solved.joinedAnswer());
                same = verdict.same();
                detail = verdict.reason();
            }
            if (same) {
                return new Generated(v, answer, "독립 풀이 같음(" + attempt + "번째 시도)", attempt, null);
            }
            feedback = "독립 풀이의 답이 다르다(" + detail + "). 만든 답: " + v.joinedAnswer() + ", 독립 풀이: " + solved.joinedAnswer();
            lastFailure = "검산 불일치: " + detail;
        }
        return new Generated(null, null, null, MAX_ATTEMPTS, lastFailure == null ? "만들지 못함" : lastFailure);
    }

    /** 변형 문제에 실제로 실릴 그림: 원문 그림을 그대로 쓰면 그것, 그림 틀이면 그려서 */
    private List<byte[]> figuresForSolving(AiTasks.SheetVariant v, Source s) {
        if ("reuse".equals(v.figureMode())) {
            return s.figures();
        }
        if (!"template".equals(v.figureMode())) {
            return List.of();
        }
        List<byte[]> out = new ArrayList<>();
        for (AiTasks.TemplateFigure t : v.templates()) {
            try {
                Path tmp = Files.createTempFile("variant-figure", ".png");
                try {
                    templates.draw(t.name(), t.params(), tmp);
                    out.add(read(tmp));
                } finally {
                    Files.deleteIfExists(tmp);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    /** 객관식은 ①~⑤, 주관식은 하위 문항 답을 "(1) … (2) …"로 */
    static String answerOf(AiTasks.SheetVariant v, boolean choice) {
        if (choice) {
            return String.valueOf(CIRCLED.charAt(Math.max(0, Math.min(4, v.choiceAnswer() - 1))));
        }
        return v.joinedAnswer();
    }

    // ---------- 3. 저장 ----------

    /** @return 저장한 변형 문제 id */
    @Transactional
    public long save(long originId, Generated g, Path workDir) {
        if (!g.ok()) {
            throw new IllegalArgumentException("통과하지 못한 변형은 저장하지 않는다");
        }
        Problem origin = problems.findById(originId).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
        AiTasks.SheetVariant v = braced(g.variant());
        Problem copy = problems.save(origin.aiVariant(v.body(), v.choices()));
        String body = v.body();
        if ("reuse".equals(v.figureMode())) {
            Map<String, String> renamed = new HashMap<>();
            for (Figure f : origin.getFigures()) {
                if (body.contains("[그림:" + f.getMarker() + "]")) {
                    String marker = lifecycle.copyFigure(f, "v" + copy.getId());
                    renamed.put(f.getMarker(), marker);
                    copy.addFigure(marker, ImageStorage.figurePath(marker), f.getDisplayWidth(), f.getWidthCm());
                }
            }
            body = ProblemLifecycleService.rename(body, renamed);
        } else if ("template".equals(v.figureMode())) {
            for (int i = 0; i < v.templates().size(); i++) {
                AiTasks.TemplateFigure t = v.templates().get(i);
                String marker = "v" + copy.getId() + "_" + (i + 1);
                FigureTemplateBridge.Drawn drawn = templates.draw(t.name(), t.params(), workDir.resolve(marker + ".png"));
                try (InputStream in = Files.newInputStream(drawn.file())) {
                    storage.saveFigure(marker, in);
                } catch (IOException e) {
                    throw new UncheckedIOException("그림을 저장할 수 없습니다", e);
                }
                copy.addFigure(marker, ImageStorage.figurePath(marker), drawn.displayWidth(), drawn.widthCm());
                body = body.replace(AiTasks.TemplateFigure.placeholder(i + 1), "[그림:" + marker + "]");
            }
        }
        copy.edit(copy.getType(), body, v.choices(), copy.getPage());
        String answer = braced(g.answer());
        copy.enterAnswer(answer);
        copy.setAnswers(json(AnswerCompare.parts(answer)));
        copy.setExplanationSummary(v.explanation());
        if (copy.isEssay() && !v.rubric().isBlank()) {
            copy.setRubric(v.rubric());
        }
        copy.appendAiLog(LocalDateTime.now().withNano(0) + " VARIANT " + v.response().model() + " · " + g.check()
                + " · 그림 " + v.figureMode() + (v.templates().isEmpty() ? "" : "(" + v.templateNames() + ")")
                + " · " + cut(v.changes(), 80));
        problems.flush();
        try {
            List<String> failed = trial.convert(snapshots.of(copy)).failedMath();
            if (!failed.isEmpty()) {
                copy.markConvertError();
            }
        } catch (PandocException e) {
            log.warn("변형 {} 시험 변환 실패: {}", copy.getId(), e.getMessage());
        }
        log.info("변형 문제 {} ← 원본 {} ({})", copy.getId(), originId, g.check());
        return copy.getId();
    }

    /** 이 원본의 저장된 변형 본문 전부(새로 만들 때 겹치지 않게) */
    @Transactional(readOnly = true)
    public List<String> storedBodies(long originId) {
        return problems.findByOriginProblemId(originId).stream().map(Problem::getBodyMarkdown).toList();
    }

    /** 첨자 하나짜리 명령어: 1260^\circ, a_\alpha */
    private static final Pattern BARE_SCRIPT = Pattern.compile("([\\^_])(\\\\[a-zA-Z]+)");

    /**
     * AI가 쓴 변형 글의 첨자를 중괄호로 감싼다(1260^\circ → 1260^{\circ}). Word를 거치면 중괄호가 붙어 돌아와 역변환 비교가
     * 어긋나기 때문이다. <b>AI가 새로 쓴 글에만</b> 쓴다(원본 본문은 절대 원칙 1에 따라 그대로).
     */
    static String braced(String text) {
        return text == null ? null : BARE_SCRIPT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(m.group(1) + "{" + m.group(2) + "}"));
    }

    private static AiTasks.SheetVariant braced(AiTasks.SheetVariant v) {
        return new AiTasks.SheetVariant(v.figureMode(), v.templates(), braced(v.body()),
                v.choices().stream().map(VariantService::braced).toList(), v.answers().stream().map(VariantService::braced).toList(),
                v.choiceAnswer(), braced(v.explanation()), braced(v.rubric()), v.changes(), v.problems(), v.response());
    }

    /** 다시 쓸 수 있는 저장된 변형: 검산을 통과해 저장된 AI 변형 중 정상인 것(오래된 것부터) */
    @Transactional(readOnly = true)
    public List<Long> stored(long originId) {
        return problems.findByOriginProblemId(originId).stream()
                .filter(p -> p.getSourceKind() == SourceKind.AI_VARIANT && p.getQualityStatus() == QualityStatus.NORMAL)
                .map(Problem::getId).sorted().toList();
    }

    /** AI에 보낼 그림의 긴 변 최대 픽셀(그림 속 숫자를 읽기에 충분하고, API 그림 크기 제한·비용 안) */
    static final int MAX_SIDE = 1000;

    /** 저장된 600dpi 그림을 줄여 PNG로(저장 파일은 그대로) */
    static byte[] read(Path file) {
        try {
            java.awt.image.BufferedImage src = javax.imageio.ImageIO.read(file.toFile());
            if (src == null) {
                return Files.readAllBytes(file);
            }
            double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(src.getWidth(), src.getHeight()));
            int w = Math.max(1, (int) Math.round(src.getWidth() * scale));
            int h = Math.max(1, (int) Math.round(src.getHeight() * scale));
            java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
            java.awt.Graphics2D g = out.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(src, 0, 0, w, h, null);
            g.dispose();
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("그림을 읽을 수 없습니다: " + file.getFileName(), e);
        }
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String cut(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }
}
