package com.mathworksheet.split.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.ocr.domain.OcrJob;
import com.mathworksheet.ocr.domain.OcrResult;
import com.mathworksheet.ocr.domain.SourceImage;
import com.mathworksheet.ocr.domain.UploadBatch;
import com.mathworksheet.ocr.repository.OcrJobRepository;
import com.mathworksheet.ocr.repository.OcrResultRepository;
import com.mathworksheet.ocr.repository.SourceImageRepository;
import com.mathworksheet.ocr.repository.UploadBatchRepository;
import com.mathworksheet.ocr.service.OcrCompletedEvent;
import com.mathworksheet.ocr.service.OcrQueuedEvent;
import com.mathworksheet.ocr.service.PhotoRegistrationService;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemGroup;
import com.mathworksheet.problem.repository.ProblemGroupRepository;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.structure.ProblemStructurer;
import com.mathworksheet.problem.structure.ProblemStructurer.Structured;
import com.mathworksheet.split.BodyCutter;
import com.mathworksheet.split.BodyCutter.Cut;
import com.mathworksheet.split.BodyCutter.Piece;
import com.mathworksheet.split.Box;
import com.mathworksheet.split.OcrPage;
import com.mathworksheet.split.OcrPage.Line;
import com.mathworksheet.split.RegionProposer;
import com.mathworksheet.split.SplitDraftContent;
import com.mathworksheet.split.SplitDraftContent.Item;
import com.mathworksheet.split.SplitDraftContent.Kind;
import com.mathworksheet.split.SplitDraftContent.Region;
import com.mathworksheet.split.domain.SplitDraft;
import com.mathworksheet.split.repository.SplitDraftRepository;
import com.mathworksheet.split.service.SplitDtos.ConfirmRequest;
import com.mathworksheet.split.service.SplitDtos.ConfirmResult;
import com.mathworksheet.split.service.SplitDtos.ImageSplit;
import com.mathworksheet.split.service.SplitDtos.ItemView;
import com.mathworksheet.split.service.SplitDtos.LineView;
import com.mathworksheet.split.service.SplitDtos.SplitView;

/**
 * 문제 나누기(설계서 5장 3단계). OCR이 끝난 사진마다 경계를 추천하고, 선생님이 영역을 고쳐 확정하면
 * 문제마다 "검수 대기" 문제를 만든다.
 * <p>
 * 확정 전 결과는 업로드 묶음 하나에 JSON 하나로 둔다({@link SplitDraft}). 사진 두 장에 걸친 문제(합치기)와
 * 공통 지문 묶음이 사진 경계를 넘나들기 때문이다. 확정할 때 영역 겹침·누락을 검사한다.
 */
@Service
public class SplitService {

    private static final Logger log = LoggerFactory.getLogger(SplitService.class);
    static final int PREVIEW_LENGTH = 80;

    private final UploadBatchRepository batches;
    private final SourceImageRepository images;
    private final OcrJobRepository jobs;
    private final OcrResultRepository results;
    private final SplitDraftRepository drafts;
    private final ProblemRepository problems;
    private final ProblemGroupRepository groups;
    private final RegionProposer proposer = new RegionProposer();
    private final ObjectMapper json = new ObjectMapper();

    public SplitService(UploadBatchRepository batches, SourceImageRepository images, OcrJobRepository jobs,
                        OcrResultRepository results, SplitDraftRepository drafts, ProblemRepository problems,
                        ProblemGroupRepository groups) {
        this.batches = batches;
        this.images = images;
        this.jobs = jobs;
        this.results = results;
        this.drafts = drafts;
        this.problems = problems;
        this.groups = groups;
    }

    // ---------- 추천 ----------

    /** OCR 시작 때 빈 초안을 만들어 둔다. 작업 스레드들이 동시에 처음 만들다 부딪히지 않게 */
    @EventListener
    public void onOcrQueued(OcrQueuedEvent event) {
        if (!drafts.existsById(event.batchId())) {
            drafts.save(new SplitDraft(event.batchId(), write(new SplitDraftContent(List.of()))));
        }
    }

    /**
     * OCR 원문이 저장된 트랜잭션 안에서 불린다. 추천 영역을 초안의 사진 순서 자리에 넣는다.
     * 같은 묶음의 사진이 동시에 끝날 수 있어 초안 행을 잠그고 쓴다.
     */
    @EventListener
    public void onOcrCompleted(OcrCompletedEvent event) {
        SourceImage image = images.findById(event.imageId()).orElseThrow();
        OcrResult result = results.findByImageId(image.getId()).orElseThrow();
        OcrPage page = OcrPage.parse(result.getRawJson());
        if (!page.consistent()) {
            log.warn("사진 {}: 줄 글자를 이어 붙인 것이 원문과 다릅니다. 본문 미리보기가 원문과 다를 수 있습니다", image.getId());
        }
        Long batchId = image.getBatch().getId();
        SplitDraft draft = drafts.findForUpdate(batchId)
                .orElseGet(() -> drafts.save(new SplitDraft(batchId, write(new SplitDraftContent(List.of())))));
        SplitDraftContent content = read(draft);
        if (content.items().stream().anyMatch(i -> touches(i, image.getId()))) {
            return;
        }
        List<Item> proposed = proposer.propose(image.getId(), page, () -> newKey());

        // 사진 순서 자리: 이 사진보다 뒤 사진에서 시작하는 첫 항목 앞
        Map<Long, Integer> order = sortOrders(batchId);
        int mine = order.getOrDefault(image.getId(), 0);
        List<Item> items = new ArrayList<>(content.items());
        int at = items.size();
        for (int i = 0; i < items.size(); i++) {
            if (firstImageOrder(items.get(i), order) > mine) {
                at = i;
                break;
            }
        }
        items.addAll(at, proposed);
        draft.replace(write(new SplitDraftContent(items)));
    }

    // ---------- 조회 ----------

    @Transactional(readOnly = true)
    public SplitView view(Long batchId) {
        UploadBatch batch = batch(batchId);
        SplitDraft draft = drafts.findById(batchId).orElse(null);
        SplitDraftContent content = draft == null ? new SplitDraftContent(List.of()) : read(draft);
        return view(batch, draft == null ? 0 : draft.getVersion(), content);
    }

    private SplitView view(UploadBatch batch, long version, SplitDraftContent content) {
        List<SourceImage> list = images.findByBatchIdOrderBySortOrderAscIdAsc(batch.getId());
        Map<Long, OcrPage> pages = pages(list);
        Map<Long, String> status = new HashMap<>();
        for (OcrJob j : jobs.findByImageBatchId(batch.getId())) {
            status.put(j.getImage().getId(), j.getStatus().name());
        }
        Map<Long, SourceImage> byId = list.stream().collect(Collectors.toMap(SourceImage::getId, i -> i));

        List<ItemView> items = new ArrayList<>();
        Map<Long, String> previousNumber = new HashMap<>();
        Set<Long> seenImage = new HashSet<>();
        for (Item item : content.items()) {
            List<String> warnings = new ArrayList<>();
            Cut cut = BodyCutter.cut(pieces(item, pages), item.kind() == Kind.STEM);
            Long first = item.regions().isEmpty() ? null : item.regions().get(0).imageId();
            if (cut.lines().isEmpty()) {
                warnings.add("이 영역에서 읽은 글자가 없습니다. 검수 때 직접 입력해야 합니다.");
            }
            if (first != null) {
                boolean firstOnImage = seenImage.add(first);
                SourceImage img = byId.get(first);
                if (item.number() == null && firstOnImage && img != null && img.getSortOrder() > 1) {
                    warnings.add("번호가 없습니다. 앞 사진에서 이어진 문제라면 앞 문제와 합쳐 주세요.");
                }
                if (item.kind() == Kind.PROBLEM && item.number() != null) {
                    String prev = previousNumber.put(first, item.number());
                    if (prev != null && !follows(prev, item.number())) {
                        warnings.add("번호 확인: " + prev + " 다음이 " + item.number() + "입니다. 빠진 문제가 없는지 확인해 주세요.");
                    }
                }
            }
            items.add(new ItemView(item.key(), item.kind(), item.number(), item.groupKey(), item.regions(),
                    preview(cut.body()), cut.lines().size(), warnings));
        }

        Map<Long, Map<Integer, List<String>>> assignment = assignment(content, pages);
        List<ImageSplit> imageViews = new ArrayList<>();
        for (SourceImage i : list) {
            OcrPage page = pages.get(i.getId());
            List<LineView> lines = new ArrayList<>();
            List<Box> figures = new ArrayList<>();
            List<Box> unread = List.of();
            List<String> warnings = new ArrayList<>();
            int uncovered = 0;
            int overlaps = 0;
            if (page != null) {
                Map<Integer, List<String>> assigned = assignment.getOrDefault(i.getId(), Map.of());
                for (Line l : page.lines()) {
                    if (l.isFigure()) {
                        figures.add(l.box());
                    }
                    if (!l.isContent()) {
                        continue;
                    }
                    List<String> keys = assigned.getOrDefault(l.index(), List.of());
                    if (!i.isSplitConfirmed()) {
                        if (keys.isEmpty() && !l.text().isBlank()) {
                            uncovered++;
                        } else if (keys.size() > 1) {
                            overlaps++;
                        }
                    }
                    lines.add(new LineView(l.index(), l.type(), l.box(), keys));
                }
                unread = page.unreadBoxes();
                if (!unread.isEmpty()) {
                    warnings.add("글자를 읽지 못한 곳이 " + unread.size() + "군데 있습니다(빗금). 문제가 통째로 빠졌는지 확인해 주세요.");
                }
                if (!page.consistent()) {
                    warnings.add("이 사진은 본문 미리보기가 원문과 다를 수 있습니다. 검수 때 원본과 꼭 비교해 주세요.");
                }
            }
            imageViews.add(new ImageSplit(i.getId(), i.getOriginalName(), PhotoRegistrationService.imageUrl(i.getId()),
                    i.getWidth(), i.getHeight(), status.getOrDefault(i.getId(), "NOT_STARTED"), i.isSplitConfirmed(),
                    lines, figures, unread, uncovered, overlaps, warnings));
        }
        return new SplitView(batch.getId(), version, batch.getTextbook(), batch.getGrade(), imageViews, items);
    }

    // ---------- 저장 ----------

    @Transactional
    public SplitView save(Long batchId, long version, SplitDraftContent content) {
        UploadBatch batch = batch(batchId);
        SplitDraft draft = drafts.findById(batchId)
                .orElseThrow(() -> ApiException.badRequest("아직 글자 읽기가 끝난 사진이 없습니다."));
        if (!Objects.equals(draft.getVersion(), version)) {
            throw ApiException.conflict();
        }
        validate(batchId, content);
        draft.replace(write(content));
        drafts.flush();
        return view(batch, draft.getVersion(), content);
    }

    private void validate(Long batchId, SplitDraftContent content) {
        Map<Long, SourceImage> mine = images.findByBatchIdOrderBySortOrderAscIdAsc(batchId).stream()
                .collect(Collectors.toMap(SourceImage::getId, i -> i));
        Set<String> keys = new HashSet<>();
        Set<String> stems = content.items().stream().filter(i -> i.kind() == Kind.STEM).map(Item::key)
                .collect(Collectors.toSet());
        for (Item item : content.items()) {
            if (item.key() == null || item.key().isBlank() || !keys.add(item.key())) {
                throw ApiException.badRequest("나누기 항목의 구분자가 비었거나 겹칩니다.");
            }
            if (item.kind() == null) {
                throw ApiException.badRequest("문제인지 공통 지문인지 정해 주세요.");
            }
            if (item.regions().isEmpty()) {
                throw ApiException.badRequest("영역이 없는 문제가 있습니다. 영역을 그리거나 문제를 지워 주세요.");
            }
            if (item.number() != null && item.number().length() > 20) {
                throw ApiException.badRequest("원번호는 20자까지 쓸 수 있습니다.");
            }
            if (item.groupKey() != null && (item.kind() == Kind.STEM || !stems.contains(item.groupKey()))) {
                throw ApiException.badRequest("묶음 문제의 공통 지문을 찾을 수 없습니다.");
            }
            for (Region r : item.regions()) {
                SourceImage image = mine.get(r.imageId());
                if (image == null) {
                    throw ApiException.badRequest("이 등록에 없는 사진의 영역이 있습니다.");
                }
                if (image.isSplitConfirmed()) {
                    throw ApiException.badRequest("'" + image.getOriginalName() + "'은 이미 나누기를 확정했습니다.");
                }
                if (r.width() <= 0 || r.height() <= 0 || r.x() < 0 || r.y() < 0
                        || (image.getWidth() != null && r.x() + r.width() > image.getWidth())
                        || (image.getHeight() != null && r.y() + r.height() > image.getHeight())) {
                    throw ApiException.badRequest("'" + image.getOriginalName() + "'의 영역이 사진 밖으로 나갔습니다.");
                }
            }
        }
    }

    // ---------- 확정 ----------

    /**
     * 고른 사진의 나누기를 확정한다. 다른 사진과 합친 문제·묶음은 관련 사진을 함께 확정해야 한다.
     * 겹친 줄이 있으면 막고, 어느 문제에도 안 들어간 줄은 ignoreUncovered일 때만 넘어간다.
     */
    @Transactional
    public ConfirmResult confirm(Long batchId, ConfirmRequest request) {
        UploadBatch batch = batch(batchId);
        SplitDraft draft = drafts.findById(batchId)
                .orElseThrow(() -> ApiException.badRequest("아직 글자 읽기가 끝난 사진이 없습니다."));
        if (!Objects.equals(draft.getVersion(), request.version())) {
            throw ApiException.conflict();
        }
        SplitDraftContent content = read(draft);
        Map<Long, SourceImage> mine = images.findByBatchIdOrderBySortOrderAscIdAsc(batchId).stream()
                .collect(Collectors.toMap(SourceImage::getId, i -> i, (a, b) -> a, LinkedHashMap::new));
        Set<Long> target = new HashSet<>(request.imageIds());
        if (target.isEmpty()) {
            throw ApiException.badRequest("확정할 사진을 골라 주세요.");
        }
        Map<Long, OcrPage> pages = pages(new ArrayList<>(mine.values()));
        for (Long id : target) {
            SourceImage image = mine.get(id);
            if (image == null) {
                throw ApiException.badRequest("이 등록에 없는 사진입니다.");
            }
            if (image.isSplitConfirmed()) {
                throw ApiException.badRequest("'" + image.getOriginalName() + "'은 이미 확정했습니다.");
            }
            if (!pages.containsKey(id)) {
                throw ApiException.badRequest("'" + image.getOriginalName() + "'은 아직 글자 읽기가 끝나지 않았습니다.");
            }
        }

        List<Item> chosen = content.items().stream()
                .filter(i -> i.regions().stream().anyMatch(r -> target.contains(r.imageId())))
                .toList();
        Set<String> chosenKeys = chosen.stream().map(Item::key).collect(Collectors.toSet());
        for (Item item : chosen) {
            for (Region r : item.regions()) {
                if (!target.contains(r.imageId())) {
                    throw ApiException.badRequest("다음 사진과 합친 문제가 있어 '" + mine.get(r.imageId()).getOriginalName()
                            + "'도 함께 확정해야 합니다.");
                }
            }
            if (item.groupKey() != null && !chosenKeys.contains(item.groupKey())) {
                throw ApiException.badRequest("묶음 문제의 공통 지문이 다른 사진에 있습니다. 그 사진도 함께 확정해 주세요.");
            }
        }
        for (Item stem : chosen.stream().filter(i -> i.kind() == Kind.STEM).toList()) {
            boolean outside = content.items().stream()
                    .anyMatch(i -> stem.key().equals(i.groupKey()) && !chosenKeys.contains(i.key()));
            if (outside) {
                throw ApiException.badRequest("묶음 문제의 하위 문제가 다른 사진에 있습니다. 그 사진도 함께 확정해 주세요.");
            }
        }

        // 겹침·누락(설계서 5장 3단계 성공 기준)
        Map<Long, Map<Integer, List<String>>> assignment = assignment(new SplitDraftContent(chosen), pages);
        int uncovered = 0;
        for (Long id : target) {
            Map<Integer, List<String>> assigned = assignment.getOrDefault(id, Map.of());
            for (Line l : pages.get(id).lines()) {
                if (!l.isContent()) {
                    continue;
                }
                List<String> keys = assigned.getOrDefault(l.index(), List.of());
                if (keys.size() > 1) {
                    throw ApiException.badRequest("'" + mine.get(id).getOriginalName() + "'에서 두 문제의 영역이 겹칩니다: \""
                            + preview(l.text().strip()) + "\"");
                }
                if (keys.isEmpty() && !l.text().isBlank()) {
                    uncovered++;
                }
            }
        }
        if (uncovered > 0 && !request.ignoreUncovered()) {
            throw ApiException.badRequest("어느 문제에도 들어가지 않은 줄이 " + uncovered
                    + "개 있습니다. 문제가 아닌 줄(머리말, 풀이 등)이면 '나머지는 문제 아님'을 체크해 주세요.");
        }

        List<Long> created = create(batch, chosen, pages);
        for (Long id : target) {
            mine.get(id).confirmSplit();
        }
        List<Item> remaining = content.items().stream().filter(i -> !chosenKeys.contains(i.key())).toList();
        SplitDraftContent next = new SplitDraftContent(remaining);
        draft.replace(write(next));
        drafts.flush();
        log.info("나누기 확정: 묶음 {} 사진 {}장 → 문제 {}개", batchId, target.size(), created.size());
        return new ConfirmResult(created, view(batch, draft.getVersion(), next));
    }

    private List<Long> create(UploadBatch batch, List<Item> chosen, Map<Long, OcrPage> pages) {
        Map<String, ProblemGroup> groupByKey = new HashMap<>();
        Map<String, Integer> groupOrder = new HashMap<>();
        for (Item item : chosen) {
            if (item.kind() == Kind.STEM) {
                Cut cut = BodyCutter.cut(pieces(item, pages), true);
                ProblemGroup group = new ProblemGroup(cut.body());
                for (Region r : item.regions()) {
                    group.addRegion(r.imageId(), r.x(), r.y(), r.width(), r.height());
                }
                groupByKey.put(item.key(), groups.save(group));
            }
        }
        List<Long> ids = new ArrayList<>();
        for (Item item : chosen) {
            if (item.kind() != Kind.PROBLEM) {
                continue;
            }
            Cut cut = BodyCutter.cut(pieces(item, pages), false);
            Structured s = ProblemStructurer.structure(cut.body());
            String number = item.number() != null ? item.number() : cut.number();
            Problem p = new Problem(s.type(), s.body(), batch.getTextbook(), batch.getGrade(), null, number);
            s.choices().forEach(p::addChoice);
            for (Region r : item.regions()) {
                p.addRegion(r.imageId(), r.x(), r.y(), r.width(), r.height());
            }
            if (item.groupKey() != null) {
                int order = groupOrder.merge(item.groupKey(), 1, Integer::sum);
                p.joinGroup(groupByKey.get(item.groupKey()), order);
            }
            ids.add(problems.save(p).getId());
        }
        return ids;
    }

    // ---------- 도움 ----------

    /** 사진마다 줄 번호 → 그 줄을 영역에 담은 항목 key들 */
    private static Map<Long, Map<Integer, List<String>>> assignment(SplitDraftContent content, Map<Long, OcrPage> pages) {
        Map<Long, Map<Integer, List<String>>> result = new HashMap<>();
        for (Item item : content.items()) {
            for (Piece piece : pieces(item, pages)) {
                for (Line l : piece.page().lines()) {
                    if (l.isContent() && piece.boxes().stream().anyMatch(b -> b.containsCenterOf(l.box()))) {
                        List<String> keys = result.computeIfAbsent(piece.imageId(), k -> new HashMap<>())
                                .computeIfAbsent(l.index(), k -> new ArrayList<>());
                        if (!keys.contains(item.key())) {
                            keys.add(item.key());
                        }
                    }
                }
            }
        }
        return result;
    }

    /** 항목 영역을 사진별로 모은다(사진 순서는 영역 순서) */
    static List<Piece> pieces(Item item, Map<Long, OcrPage> pages) {
        Map<Long, List<Box>> byImage = new LinkedHashMap<>();
        for (Region r : item.regions()) {
            byImage.computeIfAbsent(r.imageId(), k -> new ArrayList<>()).add(r.box());
        }
        List<Piece> pieces = new ArrayList<>();
        byImage.forEach((imageId, boxes) -> {
            OcrPage page = pages.get(imageId);
            if (page != null) {
                pieces.add(new Piece(imageId, page, boxes));
            }
        });
        return pieces;
    }

    private Map<Long, OcrPage> pages(List<SourceImage> list) {
        Map<Long, OcrPage> pages = new HashMap<>();
        List<Long> ids = list.stream().map(SourceImage::getId).toList();
        for (OcrResult r : results.findByImageIdIn(ids)) {
            pages.put(r.getImage().getId(), OcrPage.parse(r.getRawJson()));
        }
        return pages;
    }

    private Map<Long, Integer> sortOrders(Long batchId) {
        return images.findByBatchIdOrderBySortOrderAscIdAsc(batchId).stream()
                .collect(Collectors.toMap(SourceImage::getId, SourceImage::getSortOrder));
    }

    private static int firstImageOrder(Item item, Map<Long, Integer> order) {
        return item.regions().stream().map(r -> order.getOrDefault(r.imageId(), 0)).min(Integer::compare).orElse(0);
    }

    private static boolean touches(Item item, Long imageId) {
        return item.regions().stream().anyMatch(r -> imageId.equals(r.imageId()));
    }

    /** 번호가 1 늘었는지(숫자가 아니면 판단하지 않음). "0412" 다음 "0413"도 이어진 것 */
    static boolean follows(String previous, String next) {
        try {
            return Long.parseLong(next) == Long.parseLong(previous) + 1;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private static String preview(String body) {
        String oneLine = body.replace('\n', ' ');
        return oneLine.length() <= PREVIEW_LENGTH ? oneLine : oneLine.substring(0, PREVIEW_LENGTH) + "…";
    }

    private static String newKey() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private UploadBatch batch(Long id) {
        return batches.findById(id).orElseThrow(() -> ApiException.notFound("사진 등록 기록을 찾을 수 없습니다."));
    }

    private SplitDraftContent read(SplitDraft draft) {
        try {
            return json.readValue(draft.getDraft(), SplitDraftContent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("나누기 초안을 읽을 수 없습니다: 묶음 " + draft.getBatchId(), e);
        }
    }

    private String write(SplitDraftContent content) {
        try {
            return json.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
