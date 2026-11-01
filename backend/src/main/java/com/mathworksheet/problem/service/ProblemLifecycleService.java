package com.mathworksheet.problem.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Figure;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemGroup;
import com.mathworksheet.problem.repository.FigureRepository;
import com.mathworksheet.problem.repository.ProblemGroupRepository;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

/**
 * 직접 변형과 품질 상태(설계서 6장).
 * <ul>
 *   <li>복제해서 변형: 원본을 가리키는 새 문제(확인 필요: 정답을 새로 넣어야 함). 그림은 파일까지 새 이름으로 복사하고, 복사본 본문의 그림 표시 이름만
 *       새 이름으로 바꾼다(그림 이름은 전체에서 하나뿐이어야 한다). 글자 내용은 원본 그대로다. 묶음 문제면 공통 지문도 복사한다.</li>
 *   <li>제외·다시 쓰기·이상 없음: 휴지통은 없다. 문제를 지우지 않고 제외로 둔다.</li>
 * </ul>
 */
@Service
public class ProblemLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(ProblemLifecycleService.class);
    private static final java.util.regex.Pattern FIGURE_MARKER = java.util.regex.Pattern.compile("\\[그림:([^\\]]+)]");

    private final ProblemRepository problems;
    private final ProblemGroupRepository groups;
    private final FigureRepository figures;
    private final ImageStorage storage;
    private final Clock clock;

    @Autowired
    public ProblemLifecycleService(ProblemRepository problems, ProblemGroupRepository groups, FigureRepository figures,
                                   ImageStorage storage) {
        this(problems, groups, figures, storage, Clock.systemDefaultZone());
    }

    ProblemLifecycleService(ProblemRepository problems, ProblemGroupRepository groups, FigureRepository figures,
                            ImageStorage storage, Clock clock) {
        this.problems = problems;
        this.groups = groups;
        this.figures = figures;
        this.storage = storage;
        this.clock = clock;
    }

    // ---------- 복제해서 변형 ----------

    /** @return 새 문제 id. 화면은 바로 그 문제의 검수 화면을 연다 */
    @Transactional
    public Long variant(Long id) {
        Problem origin = find(id);
        if (!origin.isUsable()) {
            throw ApiException.badRequest("제외한 문제는 복제할 수 없습니다. 먼저 '다시 쓰기'를 눌러 주세요.");
        }
        Map<String, String> renamed = new HashMap<>();

        ProblemGroup groupCopy = null;
        if (origin.getGroup() != null) {
            ProblemGroup g = origin.getGroup();
            groupCopy = groups.save(new ProblemGroup("(복사 중)"));
            for (Figure f : g.getFigures()) {
                String marker = copyFigure(f, "g" + groupCopy.getId());
                renamed.put(f.getMarker(), marker);
                groupCopy.addFigure(marker, ImageStorage.figurePath(marker), f.getDisplayWidth());
            }
            groupCopy.editStem(rename(g.getStemMarkdown(), renamed));
        }

        // 그림 이름은 새 문제 id로 짓는다: 먼저 저장해 id를 받는다
        Problem copy = problems.save(origin.variant(origin.getBodyMarkdown(),
                origin.getChoices().stream().map(c -> c.getContentMarkdown()).toList()));
        for (Figure f : origin.getFigures()) {
            String marker = copyFigure(f, "p" + copy.getId());
            renamed.put(f.getMarker(), marker);
            copy.addFigure(marker, ImageStorage.figurePath(marker), f.getDisplayWidth());
        }
        copy.edit(copy.getType(), rename(copy.getBodyMarkdown(), renamed),
                copy.getChoices().stream().map(c -> rename(c.getContentMarkdown(), renamed)).toList(), copy.getPage(),
                origin.hasImageChoices());
        if (groupCopy != null) {
            copy.joinGroup(groupCopy, 1);
        }
        problems.flush();
        log.info("변형 문제 {} ← 원본 {}", copy.getId(), id);
        return copy.getId();
    }

    /** 그림 파일을 새 이름으로 복사한다. 지운 그림 이름은 다시 쓰지 않는다(FigureService와 같은 규칙) */
    public String copyFigure(Figure f, String prefix) {
        String marker = null;
        for (int n = 1; marker == null; n++) {
            String candidate = prefix + "_" + n;
            if (figures.findByMarker(candidate).isEmpty() && !storage.exists(ImageStorage.figurePath(candidate))) {
                marker = candidate;
            }
        }
        try (InputStream in = Files.newInputStream(storage.resolve(f.getFilePath()))) {
            storage.saveFigure(marker, in);
        } catch (IOException e) {
            throw new UncheckedIOException("그림을 복사할 수 없습니다: " + f.getMarker(), e);
        }
        return marker;
    }

    /** 그림 표시 [그림:옛이름] → [그림:새이름]. 다른 글자는 그대로 */
    public static String rename(String text, Map<String, String> renamed) {
        if (text == null || renamed.isEmpty()) {
            return text;
        }
        Matcher m = FIGURE_MARKER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String to = renamed.getOrDefault(m.group(1), m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement("[그림:" + to + "]"));
        }
        m.appendTail(out);
        return out.toString();
    }

    // ---------- 품질 상태(제외·다시 쓰기·이상 없음) ----------

    /** 제외: 시험지에 쓰지 않는다. 지우지 않으므로 담긴 문제지·변형 문제의 원본 연결이 그대로 남는다 */
    @Transactional
    public void exclude(Long id) {
        find(id).exclude();
    }

    @Transactional
    public void reuse(Long id) {
        find(id).reuse();
    }

    /** "이상 없음": 확인 필요 표시를 없앤다 */
    @Transactional
    public void markNormal(Long id) {
        find(id).markNormal();
    }

    private Problem find(Long id) {
        return problems.findById(id).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
    }
}
