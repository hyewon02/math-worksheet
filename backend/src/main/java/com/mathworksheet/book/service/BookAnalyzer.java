package com.mathworksheet.book.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.book.domain.AnswerSource;
import com.mathworksheet.book.domain.Book;
import com.mathworksheet.book.domain.BookFile;
import com.mathworksheet.book.domain.RangeKind;
import com.mathworksheet.book.domain.Section;
import com.mathworksheet.book.domain.Unit;
import com.mathworksheet.book.domain.UnitRange;
import com.mathworksheet.book.repository.AnswerSourceRepository;
import com.mathworksheet.book.repository.BookFileRepository;
import com.mathworksheet.book.repository.SectionRepository;
import com.mathworksheet.book.repository.UnitRangeRepository;
import com.mathworksheet.book.repository.UnitRepository;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.pdf.PageInputs;
import com.mathworksheet.pdf.answer.AnswerEntry;
import com.mathworksheet.pdf.answer.AnswerKeyParser;
import com.mathworksheet.pdf.answer.AnswerMatcher;
import com.mathworksheet.pdf.figure.FigureRenderer;
import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.PdfProblemSplitter;
import com.mathworksheet.pdf.split.SectionRules;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.quality.DifficultyMarks;
import com.mathworksheet.problem.quality.DisplayEdits;
import com.mathworksheet.problem.quality.ProblemChecks;
import com.mathworksheet.problem.structure.ProblemStructurer;
import com.mathworksheet.problem.quality.SimpleRule;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;
import com.mathworksheet.variant.FigureTemplateBridge;

/**
 * 책 등록의 분석 단계(설계서 5장 A-4~A-7, A-10 일부): 확정한 구역 규칙으로 문제를 나누고, 정답지를 읽어 짝짓고,
 * 그림을 600dpi 회색조로 렌더링해 문제로 저장한다. AI 처리는 {@link BookAiStep}이 이어서 한다.
 * <p>
 * 본문·보기는 나누기 결과(Mathpix 원문 줄을 이은 것) 그대로 저장한다(절대 원칙 1). 그림 표시 이름만 책·파일 기준으로 바꾼다
 * (그림 이름은 전체에서 하나뿐이어야 한다). 다시 실행하면 이 책의 원본 문제·정답 원문을 지우고 새로 만든다.
 */
@Component
public class BookAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(BookAnalyzer.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 분석 결과 한 문제: 저장한 문제 + 나누기 결과 + 정답 짝짓기 결과 */
    public record Analyzed(Problem problem, ExtractedProblem extracted, AnswerMatcher.Match match, boolean hasFigure) {
    }

    private final UnitRepository units;
    private final UnitRangeRepository ranges;
    private final BookFileRepository files;
    private final SectionRepository sections;
    private final AnswerSourceRepository answerSources;
    private final ProblemRepository problems;
    private final ImageStorage storage;
    private final BookPages pages;
    private final AppPaths paths;

    public BookAnalyzer(UnitRepository units, UnitRangeRepository ranges, BookFileRepository files, SectionRepository sections,
                        AnswerSourceRepository answerSources, ProblemRepository problems, ImageStorage storage, BookPages pages,
                        AppPaths paths) {
        this.units = units;
        this.ranges = ranges;
        this.files = files;
        this.sections = sections;
        this.answerSources = answerSources;
        this.problems = problems;
        this.storage = storage;
        this.pages = pages;
        this.paths = paths;
    }

    public List<Analyzed> analyze(Book book, SectionRules rules) {
        clear(book.getId());
        Map<AnswerEntry, Long> answerFileOf = new java.util.IdentityHashMap<>();
        List<AnswerEntry> entries = readAnswers(book, answerFileOf);
        Map<String, Section> sectionByName = new LinkedHashMap<>();
        sections.findByBookIdOrderByIdAsc(book.getId()).forEach(s -> sectionByName.put(SectionRules.key(s.getName()), s));
        List<Analyzed> out = new ArrayList<>();
        for (Unit unit : units.findByBookIdOrderBySortOrderAsc(book.getId())) {
            for (UnitRange r : ranges.findByUnitIdOrderByIdAsc(unit.getId())) {
                if (r.getKind() != RangeKind.PROBLEM) {
                    continue;
                }
                BookFile file = files.findById(r.getBookFileId()).orElseThrow();
                PageInputs.Loaded loaded = pages.load(file, r.getFromPage(), r.getToPage());
                PdfProblemSplitter.Result split = new PdfProblemSplitter(rules).split(loaded.inputs());
                List<AnswerMatcher.Match> matches = AnswerMatcher.match(split.problems(), entries);
                // 렌더링한 그림은 임시 폴더에 있다가 그림 폴더로 저장한 뒤 지운다
                Path work = paths.work().resolve("figures-" + file.getId() + "-" + System.nanoTime());
                try {
                    Map<String, FigureRenderer.Rendered> rendered = render(file, split.problems(), loaded, work);
                    for (AnswerMatcher.Match m : matches) {
                        ExtractedProblem e = m.problem();
                        Section section = sectionByName.get(SectionRules.key(e.section() == null ? "" : e.section()));
                        out.add(save(book, unit, section, file, e, m, rendered, loaded, answerFileOf));
                    }
                } finally {
                    deleteQuietly(work);
                }
            }
        }
        log.info("책 {} 분석: 문제 {}개, 정답지 답 {}개", book.getTitle(), out.size(), entries.size());
        return out;
    }

    /** 다시 실행할 때: 이 책의 원본 문제(변형 제외)와 정답 원문을 지운다. 등록 중인 책이라 담긴 문제지는 없다 */
    private void clear(Long bookId) {
        problems.deleteAll(problems.findByBookIdAndOriginProblemIdIsNull(bookId));
        answerSources.deleteByBookId(bookId);
        problems.flush();
    }

    /** 단원들의 정답 쪽(중복 없이)을 읽어 정답 원문으로 저장한다 */
    private List<AnswerEntry> readAnswers(Book book, Map<AnswerEntry, Long> fileOf) {
        Map<Long, int[]> byFile = new LinkedHashMap<>();
        for (Unit u : units.findByBookIdOrderBySortOrderAsc(book.getId())) {
            for (UnitRange r : ranges.findByUnitIdOrderByIdAsc(u.getId())) {
                if (r.getKind() == RangeKind.ANSWER) {
                    byFile.merge(r.getBookFileId(), new int[] {r.getFromPage(), r.getToPage()},
                            (a, b) -> new int[] {Math.min(a[0], b[0]), Math.max(a[1], b[1])});
                }
            }
        }
        List<AnswerEntry> all = new ArrayList<>();
        for (Map.Entry<Long, int[]> e : byFile.entrySet()) {
            BookFile file = files.findById(e.getKey()).orElseThrow();
            List<AnswerKeyParser.PageInput> inputs = pages.load(file, e.getValue()[0], e.getValue()[1]).inputs().stream()
                    .map(i -> new AnswerKeyParser.PageInput(i.mathpix(), i.text())).toList();
            List<AnswerEntry> entries = AnswerKeyParser.parse(inputs);
            for (AnswerEntry a : entries) {
                answerSources.save(new AnswerSource(book.getId(), file.getId(), cut(a.head(), 300), cut(a.name(), 200), a.pageFrom(),
                        a.pageTo(), a.explicit(), a.series(), a.number(), cut(a.label(), 30), a.labeled(), a.text(), a.quick(),
                        a.rubric(), a.answerPage(), a.issues().isEmpty() ? null : String.join("\n", a.issues())));
            }
            entries.forEach(a -> fileOf.put(a, file.getId()));
            all.addAll(entries);
        }
        return all;
    }

    /** 그림을 렌더링해 그림 폴더에 새 이름으로 저장한다. 옛 표시 이름 → 렌더링 결과 */
    private Map<String, FigureRenderer.Rendered> render(BookFile file, List<ExtractedProblem> list, PageInputs.Loaded loaded,
                                                        Path work) {
        Map<String, FigureRenderer.Rendered> out = new LinkedHashMap<>();
        if (list.stream().allMatch(p -> p.figures().isEmpty())) {
            return out;
        }
        for (FigureRenderer.Rendered r : FigureRenderer.render(pages.pdf(file), list, loaded.byPage(), work)) {
            out.put(r.marker(), r);
        }
        return out;
    }

    private Analyzed save(Book book, Unit unit, Section section, BookFile file, ExtractedProblem e, AnswerMatcher.Match m,
                          Map<String, FigureRenderer.Rendered> rendered, PageInputs.Loaded loaded, Map<AnswerEntry, Long> answerFileOf) {
        ProblemType type = e.essay() ? ProblemType.ESSAY
                : e.markers().kind() == ExtractedProblem.MarkerKind.CHOICES ? ProblemType.CHOICE : ProblemType.SHORT;
        String body = e.body();
        // 그림 표시 이름: 책·파일 기준으로 바꾼다(글자 내용은 그대로). 렌더링에서 뺀 작은 아이콘은 표시도 뺀다
        Map<String, String> renamed = new LinkedHashMap<>();
        for (ExtractedProblem.Figure f : e.figures()) {
            FigureRenderer.Rendered r = rendered.get(f.marker());
            if (r == null || r.file() == null) {
                body = body.replace("\n[그림:" + f.marker() + "]", "").replace("[그림:" + f.marker() + "]", "");
                continue;
            }
            String marker = "b" + book.getId() + "f" + file.getId() + "_" + f.marker();
            renamed.put(f.marker(), marker);
            body = body.replace("[그림:" + f.marker() + "]", "[그림:" + marker + "]");
        }
        // 객관식: 보기 ①~⑤를 본문에서 떼어 보기 칸으로(번호 기호만 떼고 글자는 그대로). 못 나누면 본문에 둔 채 확인 필요
        List<String> choices = List.of();
        boolean choicesFailed = false;
        if (type == ProblemType.CHOICE) {
            ProblemStructurer.Structured s = ProblemStructurer.splitKnownChoices(body);
            if (s != null && s.choices().stream().noneMatch(c -> c.contains("[그림:"))) {
                body = s.body();
                choices = s.choices();
            } else {
                choicesFailed = true;
            }
        }
        Problem p = new Problem(type, body, book.getTitle(), "중" + book.getGrade(), e.printedPage(), e.label());
        choices.forEach(p::addChoice);
        List<com.mathworksheet.pdf.split.PdfProblemSplitter.PageInput> ownPages = loaded.inputs().stream().filter(i -> e.pages().contains(i.mathpix().page())).toList();
        p.setDisplayEdits(DisplayEdits.compute(body, ownPages));
        String textDiff = com.mathworksheet.problem.quality.TextLayerCheck.reason(body, ownPages);
        if (textDiff != null) {
            p.flag(textDiff);
        }
        if (choicesFailed) {
            p.flag("보기를 나누지 못함");
        }
        p.placeInBook(book.getId(), unit.getId(), section == null ? null : section.getId());
        p.markEssay(e.essay());
        p.setBookDifficulty(e.difficulty());
        String level = DifficultyMarks.level(e.difficulty(), e.section());
        if (level != null) {
            p.setDifficulty(level, "BOOK");
        }
        if (SimpleRule.isSimple(body)) {
            p.markSimple(true, "RULE");
        }
        boolean colorful = false;
        for (Map.Entry<String, String> f : renamed.entrySet()) {
            FigureRenderer.Rendered r = rendered.get(f.getKey());
            try (InputStream in = Files.newInputStream(r.file())) {
                storage.saveFigure(f.getValue(), in);
            } catch (IOException ex) {
                throw new UncheckedIOException("그림을 저장할 수 없습니다: " + f.getValue(), ex);
            }
            p.addFigure(f.getValue(), ImageStorage.figurePath(f.getValue()), width(r.widthCm()), r.widthCm());
            String small = ProblemChecks.figureTextTooSmall(r.widthCm(), minFigureTextPt(e, f.getKey(), loaded), FigureTemplateBridge.COLUMN_CM);
            if (small != null) {
                p.flag(small);
            }
            colorful |= r.colorful();
        }
        if (!e.pages().isEmpty()) {
            p.addRegion(file.getId(), e.page(), e.printedPage(), 0, 0, 0, 0);
        }
        // 고치기 창에서 정답지 그 쪽을 보여 주려고 위치를 남긴다(풀이가 있으면 풀이 쪽)
        AnswerEntry where = m.explanation() != null ? m.explanation() : m.quick();
        if (where != null && answerFileOf.containsKey(where)) {
            p.setAnswerSource(answerFileOf.get(where), where.answerPage());
        }
        // 정답: 규칙으로 뽑은 최종 답(정답지 원문의 연속된 일부)만 넣는다. 못 뽑았으면 AI 원문 인용 단계로
        String answer = m.finalAnswer().answer();
        if (answer != null) {
            setAnswer(p, answer);
        }
        for (String issue : e.issues()) {
            p.flag(issue);
        }
        if (hasTableFragment(body)) {
            p.flag("옆 내용(표 조각)이 섞였을 수 있음");
        }
        if (!m.found()) {
            p.flag("정답지에서 답을 못 찾음");
        }
        for (String issue : m.issues()) {
            if (!issue.startsWith("최종 답을 규칙으로")) {
                p.flag(issue);
            }
        }
        if (colorful) {
            p.flag("색 그림: 흑백 인쇄에서 구분되는지 확인");
        }
        if (e.printedPage() == null) {
            p.flag("인쇄 쪽 번호를 모름");
        }
        problems.save(p);
        return new Analyzed(p, e, m, !renamed.isEmpty() || body.contains("그림"));
    }

    /**
     * AI 처리까지 끝난 문제에 "확인 필요" 규칙을 붙인다(정답 인용 뒤라야 정답 유무를 알 수 있다). 표시만 하고 고치지 않는다.
     * 정답에 관한 사유가 이미 있으면 "정답 없음"을 겹쳐 붙이지 않는다.
     */
    static void applyChecks(Analyzed a) {
        Problem p = a.problem();
        int sub = a.extracted().markers().kind() == ExtractedProblem.MarkerKind.SUBQUESTIONS ? a.extracted().markers().count() : 0;
        boolean answerFlagged = p.qualityReasonList().stream().anyMatch(r -> r.contains("정답") || r.contains("답을"));
        for (String reason : ProblemChecks.reasons(p.getBodyMarkdown(), p.getAnswer(), sub)) {
            if (!(reason.equals(ProblemChecks.NO_ANSWER) && answerFlagged)) {
                p.flag(reason);
            }
        }
    }

    /** 최종 답을 정답 칸과 하위 문항별 정답(JSON)에 넣는다. 객관식인데 ①~⑤ 모양이 아니면 정답 칸은 비우고 확인 필요 */
    static void setAnswer(Problem p, String answer) {
        // 정답이 그림·표(작도, "표시하시오", 표 완성)라 글로는 "(1) (2)"처럼 번호만 남은 경우: 정답으로 넣지 않는다
        if (onlyNumbers(answer)) {
            p.markFigureAnswer();
            p.flag("정답이 그림·표라 글로 뽑지 못함(답지에는 '정답지 해설 참고'로 나감. 필요하면 정답을 글로 적기)");
            return;
        }
        try {
            p.setAnswers(JSON.writeValueAsString(AnswerCompare.parts(answer)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try {
            p.enterAnswer(answer);
        } catch (RuntimeException ex) {
            p.flag("정답 모양이 문제 형식과 다름: " + cut(answer, 40));
        }
    }

    /** 하위 문항 번호만 있고 답 글자가 없음(예: "(1)\n(2)") */
    static boolean onlyNumbers(String answer) {
        if (answer == null || answer.isBlank()) {
            return true;
        }
        List<String> parts = AnswerCompare.parts(answer);
        return parts.size() > 1 && parts.stream().allMatch(String::isBlank);
    }

    /** 줄 끝이 "… |"인 줄:Mathpix가 옆 활동 표를 글자로 읽은 조각이 문제 끝에 붙은 경우(실물: 출판사 C "동위각과 엇각 |") */
    private static final java.util.regex.Pattern TABLE_FRAGMENT = java.util.regex.Pattern.compile("(?m)^[^|\\n]*\\S\\s*\\|\\s*$");

    /** 수식 안의 |(절댓값)는 보지 않는다 */
    static boolean hasTableFragment(String body) {
        String text = body.replaceAll("\\\\\\(.*?\\\\\\)", "").replaceAll("(?s)\\\\\\[.*?\\\\\\]", "");
        return TABLE_FRAGMENT.matcher(text).find();
    }

    /** 그림 영역 안 글자 층에서 가장 작은 글자 크기(pt). 글자가 그림으로 되어 있어 없으면 null */
    private static Double minFigureTextPt(ExtractedProblem e, String marker, PageInputs.Loaded loaded) {
        ExtractedProblem.Figure figure = e.figures().stream().filter(x -> x.marker().equals(marker)).findFirst().orElse(null);
        if (figure == null) {
            return null;
        }
        for (var in : loaded.inputs()) {
            if (in.mathpix().page() == figure.page() && in.text() != null && in.mathpix().width() > 0) {
                return minTextPt(in.text().lines(), figure.region(), in.text().width() / in.mathpix().width());
            }
        }
        return null;
    }

    /** @param scale Mathpix px → pt */
    static Double minTextPt(List<com.mathworksheet.pdf.inspect.TextLine> lines, com.mathworksheet.pdf.layout.MathpixPage.Region r, double scale) {
        Double min = null;
        for (var line : lines) {
            boolean inside = line.x() >= r.x() * scale && line.right() <= (r.x() + r.width()) * scale
                    && line.y() >= r.y() * scale && line.bottom() <= (r.y() + r.height()) * scale;
            if (inside && !line.text().isBlank() && line.fontSize() > 0 && (min == null || line.fontSize() < min)) {
                min = line.fontSize();
            }
        }
        return min;
    }

    /** 그림 너비(단 너비 대비 %): 선생님이 고르는 칸의 기본값. 문제지에는 인쇄 너비를 쓴다 */
    static int width(double cm) {
        return cm < 4 ? 30 : cm < 7 ? 50 : cm < 10 ? 80 : 100;
    }

    private static String cut(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }

    private static void deleteQuietly(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // 임시 폴더라 남아도 된다
                }
            });
        } catch (IOException ignored) {
            // 임시 폴더라 남아도 된다
        }
    }

    /** 테스트용: 이 책에서 나온 문제 표시 이름들 */
    static Set<String> markers(List<Analyzed> list) {
        Set<String> out = new LinkedHashSet<>();
        list.forEach(a -> a.problem().getFigures().forEach(f -> out.add(f.getMarker())));
        return out;
    }
}
