package com.mathworksheet.review;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.ocr.domain.OcrResult;
import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.repository.OcrResultRepository;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.ocr.service.PhotoRegistrationService;
import com.mathworksheet.problem.domain.Figure;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemGroup;
import com.mathworksheet.problem.domain.ProblemGroupRegion;
import com.mathworksheet.problem.domain.ProblemRegion;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.problem.domain.Tag;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.repository.TagRepository;
import com.mathworksheet.problem.structure.ProblemStructurer;
import com.mathworksheet.review.ReviewDtos.AttachedFigure;
import com.mathworksheet.review.ReviewDtos.CompleteResult;
import com.mathworksheet.review.ReviewDtos.GroupView;
import com.mathworksheet.review.ReviewDtos.HoldRequest;
import com.mathworksheet.review.ReviewDtos.LineHint;
import com.mathworksheet.review.ReviewDtos.RegionView;
import com.mathworksheet.review.ReviewDtos.ReviewEdit;
import com.mathworksheet.review.ReviewDtos.ReviewSummary;
import com.mathworksheet.review.ReviewDtos.ReviewView;
import com.mathworksheet.review.ReviewDtos.TextMark;
import com.mathworksheet.split.BodyCutter;
import com.mathworksheet.split.BodyCutter.Piece;
import com.mathworksheet.split.Box;
import com.mathworksheet.split.OcrPage;
import com.mathworksheet.split.OcrPage.Line;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;
import com.mathworksheet.worksheet.pandoc.PandocException;
import com.mathworksheet.worksheet.service.SnapshotFactory;

/**
 * 사람 검수(설계서 5장 4단계)와 시험 변환(5단계).
 * <ul>
 *   <li>본문은 선생님이 고친 그대로 저장한다. 자동으로 정리·보정하지 않는다</li>
 *   <li>저장할 때 화면이 불러온 version과 비교해 다른 선생님의 수정을 덮어쓰지 않는다(409)</li>
 *   <li>"검수 완료"는 필수 입력을 확인하고 저장한 뒤 시험 변환을 한다. Pandoc 실행(0.2~0.5초)은 트랜잭션 밖에서 한다</li>
 * </ul>
 */
@Service
public class ReviewService {

    static final double LOW_CONFIDENCE = 0.9;
    static final int LIST_LIMIT = 200;
    static final int PREVIEW_LENGTH = 60;
    /** 원고 조립(ManuscriptAssembler)과 같은 모양 */
    static final Pattern FIGURE_MARKER = Pattern.compile("\\[그림:([^\\]]+)]");

    private final ProblemRepository problems;
    private final TagRepository tags;
    private final SourceImageRepository images;
    private final OcrResultRepository results;
    private final SnapshotFactory snapshots;
    private final TrialConverter converter;
    private final TransactionTemplate tx;
    private final TransactionTemplate readOnly;

    public ReviewService(ProblemRepository problems, TagRepository tags, SourceImageRepository images,
                         OcrResultRepository results, SnapshotFactory snapshots, TrialConverter converter,
                         PlatformTransactionManager transactionManager) {
        this.problems = problems;
        this.tags = tags;
        this.images = images;
        this.results = results;
        this.snapshots = snapshots;
        this.converter = converter;
        this.tx = new TransactionTemplate(transactionManager);
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    // ---------- 조회 ----------

    /** 다음 검수 대기 문제. 이 문제 뒤에 없으면 처음부터 */
    public Long nextId(Long afterId) {
        return readOnly.execute(s -> problems
                .findFirstByReviewStatusAndDeletedAtIsNullAndIdGreaterThanOrderByIdAsc(ReviewStatus.REVIEW_PENDING,
                        afterId == null ? 0L : afterId)
                .or(() -> problems.findFirstByReviewStatusAndDeletedAtIsNullAndIdGreaterThanOrderByIdAsc(
                        ReviewStatus.REVIEW_PENDING, 0L))
                .filter(p -> !p.getId().equals(afterId))
                .map(Problem::getId)
                .orElse(null));
    }

    public List<ReviewSummary> list(ReviewStatus status) {
        return readOnly.execute(s -> problems
                .findByReviewStatusAndDeletedAtIsNullOrderByIdAsc(status, PageRequest.of(0, LIST_LIMIT)).stream()
                .map(p -> new ReviewSummary(p.getId(), p.getReviewStatus(), p.getTextbook(), p.getOriginalNumber(),
                        preview(p.getBodyMarkdown()), p.getHoldMemo(), p.getUpdatedAt()))
                .toList());
    }

    public ReviewView get(Long id) {
        record Loaded(ReviewView view, ProblemSnapshot snapshot) {
        }
        Loaded loaded = readOnly.execute(s -> {
            Problem p = find(id);
            return new Loaded(view(p), p.getReviewStatus() == ReviewStatus.CONVERT_ERROR ? snapshots.of(p) : null);
        });
        if (loaded.snapshot() == null) {
            return loaded.view();
        }
        // 어떤 수식이 문제인지 다시 변환해 알려준다(저장하지 않는 값)
        List<String> failed = tryConvert(loaded.snapshot()).failedMath();
        ReviewView v = loaded.view();
        return new ReviewView(v.id(), v.version(), v.status(), v.holdMemo(), v.type(), v.textbook(), v.grade(), v.page(),
                v.originalNumber(), v.bodyMarkdown(), v.choices(), v.imageChoices(), v.answer(), v.answerStatus(), v.tags(),
                v.group(),
                v.regions(), v.figures(), v.attachedFigures(), v.lowConfidence(), v.marks(), failed, v.notices());
    }

    // ---------- 저장·보류·완료 ----------

    /** Ctrl+S. 완료된 문제의 본문을 고쳤으면 시험 변환을 다시 한다(설계서 5장 "완료 → 시험 변환") */
    public ReviewView save(Long id, ReviewEdit request) {
        record Saved(boolean recheck, Long version, ProblemSnapshot snapshot) {
        }
        Saved saved = tx.execute(s -> {
            Problem p = find(id);
            boolean changed = apply(p, request, false);
            problems.flush();
            boolean recheck = changed && p.getReviewStatus() == ReviewStatus.DONE;
            return new Saved(recheck, p.getVersion(), recheck ? snapshots.of(p) : null);
        });
        if (saved.recheck()) {
            applyConversion(id, saved.version(), tryConvert(saved.snapshot()));
        }
        return readOnly.execute(s -> view(find(id)));
    }

    public ReviewView hold(Long id, HoldRequest request) {
        tx.executeWithoutResult(s -> {
            Problem p = find(id);
            checkVersion(p, request.version());
            p.hold(request.memo());
        });
        return readOnly.execute(s -> view(find(id)));
    }

    /**
     * 검수 완료(Ctrl+Enter): 필수 입력 확인 → 저장 → 시험 변환 → 완료 또는 수식 변환 오류.
     * 변환이 실패한 문제는 문제은행에 보이지 않는다(담기 차단).
     */
    public CompleteResult complete(Long id, ReviewEdit request) {
        record Saved(Long version, ProblemSnapshot snapshot) {
        }
        Saved saved = tx.execute(s -> {
            Problem p = find(id);
            if (p.getReviewStatus() == ReviewStatus.DONE) {
                throw ApiException.badRequest("이미 검수를 마친 문제입니다. 고칠 내용은 '저장'을 눌러 주세요.");
            }
            apply(p, request, true);
            requireComplete(p, request);
            problems.flush();
            return new Saved(p.getVersion(), snapshots.of(p));
        });
        TrialConverter.Result result = tryConvert(saved.snapshot());
        ReviewStatus status = applyConversion(id, saved.version(), result);
        return new CompleteResult(id, status, result.failedMath(), nextId(id));
    }

    private TrialConverter.Result tryConvert(ProblemSnapshot snapshot) {
        try {
            return converter.convert(snapshot);
        } catch (PandocException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "수식을 확인하는 변환을 하지 못했습니다. 고친 내용은 저장되었으니 잠시 뒤 다시 '검수 완료'를 눌러 주세요.");
        }
    }

    /** 변환하는 사이 다른 선생님이 고쳤으면 그 저장이 다시 판단하므로 상태를 건드리지 않는다 */
    private ReviewStatus applyConversion(Long id, Long version, TrialConverter.Result result) {
        return tx.execute(s -> {
            Problem p = find(id);
            if (!Objects.equals(p.getVersion(), version)) {
                return p.getReviewStatus();
            }
            if (result.ok()) {
                p.completeReview();
            } else {
                p.markConvertError();
            }
            return p.getReviewStatus();
        });
    }

    /** @return 본문이나 보기가 바뀌었는지 */
    private boolean apply(Problem p, ReviewEdit r, boolean completing) {
        checkVersion(p, r.version());
        ProblemGroup group = p.getGroup();
        if (r.groupStem() != null && group != null && !r.groupStem().equals(group.getStemMarkdown())) {
            if (!Objects.equals(group.getVersion(), r.groupVersion())) {
                throw ApiException.conflict();
            }
            group.editStem(r.groupStem());
        }
        boolean imageChoices = r.imageChoices() && r.type() == ProblemType.CHOICE;
        boolean changed = p.edit(r.type(), r.bodyMarkdown(), r.choices() == null ? List.of() : r.choices(), r.page(),
                imageChoices);
        if (r.answerLater()) {
            p.answerLater();
        } else if (r.answer() != null && !r.answer().isBlank()) {
            p.enterAnswer(r.answer());
        } else if (completing) {
            throw ApiException.badRequest("정답을 입력해 주세요. 나중에 입력하려면 '나중에 입력'을 체크하세요.");
        } else {
            p.answerLater();
        }
        p.replaceTags(resolveTags(r.tags()));
        return changed;
    }

    private void requireComplete(Problem p, ReviewEdit r) {
        if (p.getBodyMarkdown().isBlank()) {
            throw ApiException.badRequest("본문이 비어 있습니다.");
        }
        Set<String> missing = missingFigures(p);
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("본문의 그림 표시에 해당하는 그림이 없습니다: " + String.join(", ", missing)
                    + ". 그림을 넣거나 표시를 지워 주세요.");
        }
        if (p.hasImageChoices()) {
            String first = p.getChoices().get(0).getContentMarkdown();
            if (!FIGURE_MARKER.matcher(first == null ? "" : first).find()) {
                throw ApiException.badRequest("그림형 보기에 쓸 그림을 골라 주세요.");
            }
        }
        if (p.getType() == ProblemType.CHOICE) {
            int n = p.getChoices().size();
            if ((n < 4 || n > 5) && !r.confirmChoiceCount()) {
                throw ApiException.badRequest("보기가 " + n + "개입니다. 객관식 보기는 ①부터 4개나 5개여야 합니다. "
                        + "맞으면 '그대로 완료'를 눌러 주세요.");
            }
            if (p.getAnswer() != null && "①②③④⑤".indexOf(p.getAnswer()) >= n) {
                throw ApiException.badRequest("정답 " + p.getAnswer() + "에 해당하는 보기가 없습니다.");
            }
        }
    }

    private Set<Tag> resolveTags(List<String> names) {
        Set<Tag> result = new LinkedHashSet<>();
        if (names == null) {
            return result;
        }
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            String n = name.strip();
            result.add(tags.findByName(n).orElseGet(() -> tags.save(new Tag(n))));
        }
        return result;
    }

    private static void checkVersion(Problem p, Long version) {
        if (!Objects.equals(p.getVersion(), version)) {
            throw ApiException.conflict();
        }
    }

    private Problem find(Long id) {
        return problems.findById(id)
                .filter(p -> p.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다. 삭제되었을 수 있습니다."));
    }

    // ---------- 화면 내용 ----------

    private ReviewView view(Problem p) {
        Map<Long, SourceImage> imageById = new HashMap<>();
        Map<Long, OcrPage> pages = new HashMap<>();
        Set<Long> imageIds = new LinkedHashSet<>();
        p.getRegions().forEach(r -> imageIds.add(r.getSourceImageId()));
        if (p.getGroup() != null) {
            p.getGroup().getRegions().forEach(r -> imageIds.add(r.getSourceImageId()));
        }
        images.findAllById(imageIds).forEach(i -> imageById.put(i.getId(), i));
        for (OcrResult r : results.findByImageIdIn(imageIds)) {
            pages.put(r.getImage().getId(), OcrPage.parse(r.getRawJson()));
        }

        List<RegionView> regions = new ArrayList<>();
        Map<Long, List<Box>> problemBoxes = new LinkedHashMap<>();
        Map<Long, List<Box>> allBoxes = new LinkedHashMap<>();
        if (p.getGroup() != null) {
            for (ProblemGroupRegion r : p.getGroup().getRegions()) {
                Box box = new Box(r.getX(), r.getY(), r.getWidth(), r.getHeight());
                regions.add(regionView(r.getSourceImageId(), imageById, box, true));
                allBoxes.computeIfAbsent(r.getSourceImageId(), k -> new ArrayList<>()).add(box);
            }
        }
        for (ProblemRegion r : p.getRegions()) {
            Box box = new Box(r.getX(), r.getY(), r.getWidth(), r.getHeight());
            regions.add(regionView(r.getSourceImageId(), imageById, box, false));
            problemBoxes.computeIfAbsent(r.getSourceImageId(), k -> new ArrayList<>()).add(box);
            allBoxes.computeIfAbsent(r.getSourceImageId(), k -> new ArrayList<>()).add(box);
        }

        List<Piece> pieces = new ArrayList<>();
        problemBoxes.forEach((imageId, boxes) -> {
            if (pages.containsKey(imageId)) {
                pieces.add(new Piece(imageId, pages.get(imageId), boxes));
            }
        });

        // 그림 추천·신뢰도 밑줄은 공통 지문 영역까지 본다
        List<LineHint> figures = new ArrayList<>();
        List<LineHint> lowConfidence = new ArrayList<>();
        allBoxes.forEach((imageId, boxes) -> {
            OcrPage page = pages.get(imageId);
            if (page == null) {
                return;
            }
            for (Line l : page.lines()) {
                if (l.box() == null || boxes.stream().noneMatch(b -> b.containsCenterOf(l.box()))) {
                    continue;
                }
                if (l.isFigure()) {
                    figures.add(new LineHint(imageId, l.box(), "", l.confidence()));
                } else if (l.isContent() && l.confidence() < LOW_CONFIDENCE && !l.text().isBlank()) {
                    lowConfidence.add(new LineHint(imageId, l.box(), l.text().strip(), l.confidence()));
                }
            }
        });

        List<TextMark> marks = new ArrayList<>();
        ReviewMarks.find(p.getBodyMarkdown()).forEach(m -> marks.add(new TextMark("body", m.start(), m.end(), m.reason())));
        for (int i = 0; i < p.getChoices().size(); i++) {
            String field = "choice" + (i + 1);
            ReviewMarks.find(p.getChoices().get(i).getContentMarkdown())
                    .forEach(m -> marks.add(new TextMark(field, m.start(), m.end(), m.reason())));
        }

        GroupView group = null;
        if (p.getGroup() != null) {
            ProblemGroup g = p.getGroup();
            ReviewMarks.find(g.getStemMarkdown())
                    .forEach(m -> marks.add(new TextMark("groupStem", m.start(), m.end(), m.reason())));
            group = new GroupView(g.getId(), g.getVersion(), g.getStemMarkdown(), p.getGroupOrder(),
                    (int) problems.countByGroupIdAndDeletedAtIsNull(g.getId()));
        }

        Set<String> used = markersInText(p);
        List<AttachedFigure> attached = new ArrayList<>();
        if (p.getGroup() != null) {
            p.getGroup().getFigures().forEach(f -> attached.add(attachedFigure(f, true, used)));
        }
        p.getFigures().forEach(f -> attached.add(attachedFigure(f, false, used)));

        return new ReviewView(p.getId(), p.getVersion(), p.getReviewStatus(), p.getHoldMemo(), p.getType(),
                p.getTextbook(), p.getGrade(), p.getPage(), p.getOriginalNumber(), p.getBodyMarkdown(),
                p.getChoices().stream().map(c -> c.getContentMarkdown()).toList(), p.hasImageChoices(), p.getAnswer(),
                p.getAnswerStatus(),
                p.getTags().stream().map(Tag::getName).toList(), group, regions, figures, attached, lowConfidence,
                marks, List.of(), notices(p, pieces, attached));
    }

    private static RegionView regionView(Long imageId, Map<Long, SourceImage> imageById, Box box, boolean groupStem) {
        SourceImage img = imageById.get(imageId);
        return new RegionView(imageId, PhotoRegistrationService.imageUrl(imageId), img == null ? null : img.getWidth(),
                img == null ? null : img.getHeight(), box, groupStem, img != null && img.isDownscaled());
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /** 주소에 파일 이름 조각을 붙여, 손질해서 파일이 바뀌면 브라우저가 옛 그림을 다시 쓰지 않게 한다 */
    private static AttachedFigure attachedFigure(Figure f, boolean groupStem, Set<String> used) {
        FigureRecipe recipe = null;
        if (f.getEditRecipe() != null) {
            try {
                recipe = JSON.readValue(f.getEditRecipe(), FigureRecipe.class);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                recipe = null;
            }
        }
        String version = Integer.toHexString(f.getFilePath().hashCode());
        return new AttachedFigure(f.getMarker(), "/api/figures/" + f.getMarker() + "?f=" + version, f.getDisplayWidth(),
                groupStem, used.contains(f.getMarker()), recipe);
    }

    /** 본문·보기·공통 지문에 있는 [그림:…] 표시 이름 */
    static Set<String> markersInText(Problem p) {
        Set<String> found = new LinkedHashSet<>();
        List<String> texts = new ArrayList<>();
        texts.add(p.getBodyMarkdown());
        p.getChoices().forEach(c -> texts.add(c.getContentMarkdown()));
        if (p.getGroup() != null) {
            texts.add(p.getGroup().getStemMarkdown());
        }
        for (String t : texts) {
            Matcher m = FIGURE_MARKER.matcher(t == null ? "" : t);
            while (m.find()) {
                found.add(m.group(1));
            }
        }
        return found;
    }

    /** 표시는 있는데 그림이 없음: 문제지에서 그림이 빠진다(설계서 9장 "누락 검사") */
    static Set<String> missingFigures(Problem p) {
        Set<String> missing = new LinkedHashSet<>(markersInText(p));
        p.getFigures().forEach(f -> missing.remove(f.getMarker()));
        if (p.getGroup() != null) {
            p.getGroup().getFigures().forEach(f -> missing.remove(f.getMarker()));
        }
        return missing;
    }

    private static List<String> notices(Problem p, List<Piece> pieces, List<AttachedFigure> attached) {
        List<String> notices = new ArrayList<>();
        Set<String> missing = missingFigures(p);
        if (!missing.isEmpty()) {
            notices.add("본문에 그림 표시가 있는데 그림이 없습니다: " + String.join(", ", missing));
        }
        attached.stream().filter(f -> !f.inBody()).forEach(f ->
                notices.add("넣어 둔 그림 " + f.marker() + "이 본문에 없습니다. 쓰지 않으면 빼 주세요."));
        if (p.getReviewStatus() == ReviewStatus.REVIEW_PENDING && !pieces.isEmpty()) {
            // 나누기 확정 때와 같은 방법으로 원문을 다시 잘라 보기를 어떻게 찾았는지 본다
            String body = BodyCutter.cut(pieces, false).body();
            if (ProblemStructurer.structure(body).style() == ProblemStructurer.ChoiceStyle.PARENTHESIZED) {
                notices.add("(1)~(5)를 보기 ①~⑤로 인식했습니다. 소문항이 아닌지 확인해 주세요.");
            }
        }
        int n = p.getChoices().size();
        if (p.getType() == ProblemType.CHOICE && (n < 4 || n > 5)) {
            notices.add("보기가 " + n + "개입니다. 객관식 보기는 ①부터 4개나 5개여야 합니다.");
        }
        if (p.getRegions().isEmpty()) {
            notices.add("원본 사진 영역이 없는 문제입니다.");
        }
        return notices;
    }

    private static String preview(String body) {
        String oneLine = body.replace('\n', ' ');
        return oneLine.length() <= PREVIEW_LENGTH ? oneLine : oneLine.substring(0, PREVIEW_LENGTH) + "…";
    }
}
