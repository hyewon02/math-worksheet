package com.mathworksheet.problem.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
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
import com.mathworksheet.problem.domain.ProblemGroupRegion;
import com.mathworksheet.problem.repository.FigureRepository;
import com.mathworksheet.problem.repository.ProblemGroupRepository;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.storage.ImageStorage;

/**
 * 변형 문제와 휴지통(설계서 6장).
 * <ul>
 *   <li>복제해서 변형: 원본을 가리키는 새 문제(검수 대기). 그림은 파일까지 새 이름으로 복사하고, 복사본 본문의 그림 표시 이름만
 *       새 이름으로 바꾼다(그림 이름은 전체에서 하나뿐이어야 한다). 글자 내용은 원본 그대로다. 묶음 문제면 공통 지문도 복사한다.</li>
 *   <li>휴지통: 지우면 휴지통으로, 30일이 지나면 실제로 지운다. 담긴 문제지는 스냅샷이 있어 그대로 다시 만들 수 있다.
 *       그림 파일은 스냅샷이 가리키므로 지우지 않는다.</li>
 * </ul>
 */
@Service
public class ProblemLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(ProblemLifecycleService.class);
    static final Duration TRASH_KEEP = Duration.ofDays(30);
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
        if (!origin.isInBank()) {
            throw ApiException.badRequest("검수를 마친 문제만 복제할 수 있습니다.");
        }
        Map<String, String> renamed = new HashMap<>();

        ProblemGroup groupCopy = null;
        if (origin.getGroup() != null) {
            ProblemGroup g = origin.getGroup();
            groupCopy = groups.save(new ProblemGroup("(복사 중)"));
            for (ProblemGroupRegion r : g.getRegions()) {
                groupCopy.addRegion(r.getSourceImageId(), r.getX(), r.getY(), r.getWidth(), r.getHeight());
            }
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
    private String copyFigure(Figure f, String prefix) {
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
    static String rename(String text, Map<String, String> renamed) {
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

    // ---------- 휴지통 ----------

    @Transactional
    public void moveToTrash(Long id) {
        find(id).moveToTrash(LocalDateTime.now(clock));
    }

    @Transactional
    public void restore(Long id) {
        problems.findById(id).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다.")).restore();
    }

    @Transactional(readOnly = true)
    public List<Problem> trash() {
        List<Problem> list = problems.findByDeletedAtIsNotNullOrderByDeletedAtDesc();
        list.forEach(p -> p.getChoices().size());
        return list;
    }

    /** 30일 지난 휴지통 문제를 실제로 지운다. {@link TrashPurger}가 앱이 켜질 때와 하루마다 부른다 */
    @Transactional
    public int purge() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minus(TRASH_KEEP);
        List<Problem> expired = problems.findByDeletedAtBefore(cutoff);
        for (Problem p : expired) {
            problems.findByOriginProblemId(p.getId()).forEach(Problem::forgetOrigin);
            ProblemGroup group = p.getGroup();
            problems.delete(p);
            problems.flush();
            if (group != null && problems.countByGroupId(group.getId()) == 0) {
                groups.delete(group);
            }
        }
        if (!expired.isEmpty()) {
            log.info("휴지통에서 30일 지난 문제 {}개를 지웠습니다", expired.size());
        }
        return expired.size();
    }

    private Problem find(Long id) {
        return problems.findById(id)
                .filter(p -> p.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다. 삭제되었을 수 있습니다."));
    }
}
