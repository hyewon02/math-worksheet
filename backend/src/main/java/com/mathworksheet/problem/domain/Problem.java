package com.mathworksheet.problem.domain;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.quality.DisplayEdits;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 문제(설계서 6장). 본문·보기는 PDF 변환 원문에서 만든 그대로이고, 문제 고치기 팝업에서 사람이 고칠 때만 바뀐다.
 * 품질 상태는 정상 / 확인 필요(사유) / 제외. 여러 선생님이 동시에 고칠 수 있어 {@code @Version} 낙관적 잠금을 건다.
 */
@Entity
@Table(name = "problem")
public class Problem {

    private static final com.fasterxml.jackson.databind.ObjectMapper DISPLAY_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    /** 객관식 정답: ① 하나, 또는 "모두 고르시오" 문제의 "①, ④" */
    private static final Pattern CHOICE_ANSWER = Pattern.compile("[①②③④⑤](\\s*,\\s*[①②③④⑤])*");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private ProblemGroup group;

    @Column(name = "group_order")
    private Integer groupOrder;

    @Column(name = "origin_problem_id")
    private Long originProblemId;

    @Column(length = 200)
    private String textbook;

    @Column(length = 10)
    private String grade;

    private Integer page;

    @Column(name = "original_number", length = 20)
    private String originalNumber;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private ProblemType type;

    @Column(length = 1000)
    private String answer;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "answer_status", nullable = false, length = 10)
    private AnswerStatus answerStatus;

    @Lob
    @Column(name = "body_markdown", nullable = false)
    private String bodyMarkdown;

    @Lob
    @Column(name = "search_text", nullable = false)
    private String searchText;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "quality_status", nullable = false, length = 10)
    private QualityStatus qualityStatus = QualityStatus.NORMAL;

    /** 확인 필요 사유. 한 줄에 하나 */
    @Lob
    @Column(name = "quality_reasons")
    private String qualityReasons;

    // ---------- 책 정보(설계서 6장, V6) ----------

    @Column(name = "book_id")
    private Long bookId;

    @Column(name = "unit_id")
    private Long unitId;

    @Column(name = "section_id")
    private Long sectionId;

    /** 문제별 표준 단원(소단원). 여러 소단원이 섞인 구역의 문제는 AI가 분류한다 */
    @Column(name = "standard_unit_id")
    private Long standardUnitId;

    @Column(name = "type_id")
    private Long typeId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "source_kind", nullable = false, length = 20)
    private SourceKind sourceKind = SourceKind.ORIGINAL;

    /** 상·중·하 */
    @Column(length = 2)
    private String difficulty;

    /** 난이도 출처: BOOK(책 표시) / AI */
    @Column(name = "difficulty_source", length = 10)
    private String difficultySource;

    /** 책 난이도 원문(예: ●●●○○, 기초 문제) */
    @Column(name = "book_difficulty", length = 30)
    private String bookDifficulty;

    /** 단순 문제(O/X·용어 빈칸 등): 시험지에서 뽑지 않는다(설계서 5장 B) */
    @Column(nullable = false)
    private boolean simple;

    /** 단순 문제 판정 출처: RULE / AI / TEACHER */
    @Column(name = "simple_source", length = 10)
    private String simpleSource;

    @Column(nullable = false)
    private boolean essay;

    /** 하위 문항별 정답(JSON 배열). 정답지 원문의 일부만 담는다 */
    @Lob
    @Column(name = "answers_json")
    private String answersJson;

    /** AI가 쓴 해설 요약(원본과 구분해 저장·표시, 절대 원칙 2) */
    @Lob
    @Column(name = "explanation_summary")
    private String explanationSummary;

    /** 정답지에서 짝지은 풀이 원문(읽기 전용, V11). 뽑힐 때 해설 요약의 입력이고 AI가 실패하면 앞부분을 해설로 쓴다 */
    @Lob
    @Column(name = "explanation_source")
    private String explanationSource;

    /** 짝지은 정답지 답의 정답 파일·파일 안 쪽(V12). 고치기 창에서 정답지 쪽을 보여 준다 */
    @Column(name = "answer_file_id")
    private Long answerFileId;

    @Column(name = "answer_file_page")
    private Integer answerFilePage;

    /** 선생님이 고치거나 확인한 때(V16). 책 다시 분석이 선생님 작업을 지우지 않게 막는다 */
    @Column(name = "teacher_touched_at")
    private LocalDateTime teacherTouchedAt;

    /** 정답이 그림인 문제(V14). 글 정답이 없으면 답지에 '그림으로 답하는 문제: 정답지 해설 참고' */
    @Column(name = "figure_answer", nullable = false)
    private boolean figureAnswer;

    /** AI 본문 대조를 끝낸 때(V11). 있으면 다시 뽑혀도 부르지 않는다 */
    @Column(name = "body_checked_at")
    private LocalDateTime bodyCheckedAt;

    /** 서술형 채점 기준(정답지 원문, 없으면 AI가 쓴 것) */
    @Lob
    private String rubric;

    /** 표시 보정 자리(JSON, {@link DisplayEdits}). 저장 본문은 그대로이고 Word·화면에 보일 때만 적용한다. 본문을 고치면 비운다 */
    @Lob
    @Column(name = "display_edits")
    private String displayEdits;

    /** AI 처리 기록(모델·시각·검산 결과, JSON 줄) */
    @Lob
    @Column(name = "ai_log")
    private String aiLog;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "problem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("number")
    private List<Choice> choices = new ArrayList<>();

    @OneToMany(mappedBy = "problem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    private List<Figure> figures = new ArrayList<>();

    @OneToMany(mappedBy = "problem", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    private List<ProblemRegion> regions = new ArrayList<>();

    protected Problem() {
    }

    public Problem(ProblemType type, String bodyMarkdown, String textbook, String grade, Integer page, String originalNumber) {
        this.type = type;
        this.bodyMarkdown = bodyMarkdown;
        this.textbook = textbook;
        this.grade = grade;
        this.page = page;
        this.originalNumber = originalNumber;
        this.answerStatus = AnswerStatus.LATER;
    }

    @PrePersist
    @PreUpdate
    void refreshSearchText() {
        String[] parts = new String[choices.size() + 1];
        parts[0] = bodyMarkdown;
        for (int i = 0; i < choices.size(); i++) {
            parts[i + 1] = choices.get(i).getContentMarkdown();
        }
        this.searchText = SearchText.of(parts);
    }

    // ---------- 변경 ----------

    public void joinGroup(ProblemGroup group, int order) {
        this.group = group;
        this.groupOrder = order;
    }

    public void addChoice(String contentMarkdown) {
        choices.add(new Choice(this, choices.size() + 1, contentMarkdown, false));
    }

    public void addFigure(String marker, String filePath, int displayWidth) {
        figures.add(Figure.ofProblem(this, marker, filePath, figures.size() + 1, displayWidth));
    }

    /** @param widthCm 인쇄 너비(cm). 없으면 null(단 너비 대비 %를 쓴다) */
    public void addFigure(String marker, String filePath, int displayWidth, Double widthCm) {
        addFigure(marker, filePath, displayWidth);
        figures.getLast().printWidth(widthCm);
    }

    /**
     * 그림(자식 행)만 바뀌어도 문제 version이 오르게 한다. 자식 행 변경은 부모 {@code @Version}을 올리지 않아
     * 담긴 문제지가 "수정됨"을 알 수 없기 때문이다(Worksheet.touch()와 같은 방식).
     */
    public void touch() {
        this.updatedAt = LocalDateTime.now();
    }

    /** 그림 목록에서 뺀다. 파일은 저장된 문제지가 쓸 수 있어 지우지 않는다 */
    public boolean removeFigure(String marker) {
        return figures.removeIf(f -> f.getMarker().equals(marker));
    }

    /** 원본 PDF 영역(책 파일 + 파일 안 쪽 + Mathpix 좌표) */
    public void addRegion(Long bookFileId, Integer filePage, Integer printedPage, int x, int y, int width, int height) {
        regions.add(new ProblemRegion(this, bookFileId, filePage, printedPage, x, y, width, height, regions.size() + 1));
    }

    // ---------- 고치기 ----------

    /**
     * 문제 고치기 저장. 본문은 사람이 고친 그대로 저장한다(정리·보정하지 않음).
     *
     * @return 본문이나 보기가 바뀌었으면 true(완료된 문제는 시험 변환을 다시 해야 한다)
     */
    public boolean edit(ProblemType type, String bodyMarkdown, List<String> choiceContents, Integer page) {
        return edit(type, bodyMarkdown, choiceContents, page, false);
    }

    /**
     * @param imageChoices 그림형 보기(설계서 9장): ①~⑤가 각각 그래프라 보기 영역 전체를 그림 1장으로 넣는다.
     *                     1번 보기 내용이 [그림:…], 나머지는 빈칸(보기 개수만 나타냄)
     */
    public boolean edit(ProblemType type, String bodyMarkdown, List<String> choiceContents, Integer page,
                        boolean imageChoices) {
        boolean contentChanged = !bodyMarkdown.equals(this.bodyMarkdown) || !choiceContents.equals(choiceContents())
                || imageChoices != hasImageChoices();
        if (!bodyMarkdown.equals(this.bodyMarkdown)) {
            this.displayEdits = null;
        }
        this.type = type;
        this.bodyMarkdown = bodyMarkdown;
        this.page = page;
        replaceChoices(choiceContents);
        choices.forEach(c -> c.markImageType(imageChoices));
        if (contentChanged) {
            // 보기만 바뀌면 문제 행이 바뀌지 않아 @PreUpdate가 돌지 않는다
            refreshSearchText();
        }
        return contentChanged;
    }

    // ---------- 품질 상태(설계서 5장) ----------

    /** 확인 필요 사유를 더한다. 제외된 문제는 제외 그대로 두고 사유만 남긴다 */
    public void flag(String reason) {
        List<String> list = new ArrayList<>(qualityReasonList());
        if (!list.contains(reason)) {
            list.add(reason);
        }
        this.qualityReasons = String.join("\n", list);
        if (qualityStatus != QualityStatus.EXCLUDED) {
            this.qualityStatus = QualityStatus.CHECK;
        }
    }

    /** 시험 변환에서 Word 수식으로 바꿀 수 없는 수식이 나옴 */
    public void markConvertError() {
        flag("수식 변환 오류");
    }

    /** 선생님의 "이상 없음": 사유를 지우고 정상으로. 다음 시험지부터 표시 없음(14장) */
    public void markNormal() {
        if (qualityStatus == QualityStatus.EXCLUDED) {
            throw ApiException.badRequest("제외한 문제입니다. 먼저 '다시 쓰기'를 눌러 주세요.");
        }
        this.qualityReasons = null;
        this.qualityStatus = QualityStatus.NORMAL;
    }

    /**
     * 고치기로 해결된 사유를 지운다(예: 수식 변환 오류가 고쳐짐). 남은 사유가 없으면 정상으로. 제외는 제외 그대로.
     *
     * @param prefix 이 글자로 시작하는 사유를 지운다
     */
    public void resolve(String prefix) {
        List<String> left = qualityReasonList().stream().filter(r -> !r.startsWith(prefix)).toList();
        this.qualityReasons = left.isEmpty() ? null : String.join("\n", left);
        if (left.isEmpty() && qualityStatus == QualityStatus.CHECK) {
            this.qualityStatus = QualityStatus.NORMAL;
        }
    }

    /** 제외: 시험지에 쓰지 않는다. 담긴 문제지는 스냅샷으로 그대로 다시 만들 수 있다 */
    public void exclude() {
        this.qualityStatus = QualityStatus.EXCLUDED;
    }

    /** 다시 쓰기: 남은 확인 필요 사유가 있으면 확인 필요로, 없으면 정상으로 */
    public void reuse() {
        if (qualityStatus != QualityStatus.EXCLUDED) {
            throw ApiException.badRequest("제외한 문제가 아닙니다.");
        }
        this.qualityStatus = qualityReasonList().isEmpty() ? QualityStatus.NORMAL : QualityStatus.CHECK;
    }

    public List<String> qualityReasonList() {
        return qualityReasons == null || qualityReasons.isBlank() ? List.of() : List.of(qualityReasons.split("\n"));
    }

    /**
     * 보기를 번호 순서대로 바꾼다. 행을 지우고 다시 넣으면 Hibernate가 INSERT를 DELETE보다 먼저 실행해
     * (problem_id, number) 유일 제약에 걸리므로, 같은 번호는 내용만 고치고 남는 번호만 지운다.
     */
    private void replaceChoices(List<String> contents) {
        if (contents.size() > 5) {
            throw ApiException.badRequest("보기는 5개까지 넣을 수 있습니다.");
        }
        for (int i = 0; i < contents.size(); i++) {
            if (i < choices.size()) {
                choices.get(i).changeContent(contents.get(i));
            } else {
                choices.add(new Choice(this, i + 1, contents.get(i), false));
            }
        }
        while (choices.size() > contents.size()) {
            choices.remove(choices.size() - 1);
        }
    }

    /** AI에 넘기는 문제 글: 본문 뒤에 보기를 "(n) 내용" 줄로 붙인다(변환 원문에서 보기가 놓인 모양과 같다). 저장하지 않는다 */
    public String textWithChoices() {
        StringBuilder s = new StringBuilder(bodyMarkdown);
        for (Choice c : choices) {
            s.append("\n(").append(c.getNumber()).append(") ").append(c.getContentMarkdown());
        }
        return s.toString();
    }

    /** 보기가 모두 그림 1장으로 되어 있는지(그림형 보기) */
    public boolean hasImageChoices() {
        return !choices.isEmpty() && choices.stream().allMatch(Choice::isImageType);
    }

    private List<String> choiceContents() {
        return choices.stream().map(Choice::getContentMarkdown).toList();
    }

    /**
     * 정답 입력(문제은행 카드에서 바로 수정, 재검수 불필요). 객관식은 ①~⑤ 중 하나.
     * 본문이 아니라 정답만 바뀌므로 시험 변환을 다시 거치지 않는다(설계서 5장).
     */
    public void enterAnswer(String answer) {
        if (answer == null || answer.isBlank()) {
            throw ApiException.badRequest("정답을 입력해 주세요. 나중에 입력하려면 '나중에 입력'을 고르세요.");
        }
        if (type == ProblemType.CHOICE && !CHOICE_ANSWER.matcher(answer.strip()).matches()) {
            throw ApiException.badRequest("객관식 정답은 ①~⑤ 중 하나를 골라 주세요.");
        }
        this.answer = answer.strip();
        this.answerStatus = AnswerStatus.ENTERED;
    }

    public void answerLater() {
        this.answer = null;
        this.answerStatus = AnswerStatus.LATER;
    }

    // ---------- 직접 변형(설계서 6장) ----------

    /**
     * "복제해서 변형": 원본을 가리키는 새 문제(확인 필요: 숫자를 바꾼 뒤 정답을 새로 넣어야 함). 본문·보기·원본 영역을
     * 복사하고 정답은 비운다. 그림·묶음은 호출하는 쪽이 복사해 붙인다.
     *
     * @param body 그림 표시 이름을 새 그림 이름으로 바꾼 본문(글자 내용은 원본과 같다)
     */
    public Problem variant(String body, List<String> choiceContents) {
        Problem copy = new Problem(type, body, textbook, grade, page, originalNumber);
        copy.originProblemId = this.id;
        choiceContents.forEach(copy::addChoice);
        regions.forEach(r -> copy.addRegion(r.getBookFileId(), r.getFilePage(), r.getPrintedPage(), r.getX(), r.getY(),
                r.getWidth(), r.getHeight()));
        copy.flag("선생님 변형: 정답을 새로 넣어 주세요");
        // 책·단원·유형·난이도는 원본에서 물려받는다(설계서 6장)
        copy.sourceKind = SourceKind.TEACHER_VARIANT;
        copy.placeInBook(bookId, unitId, sectionId);
        copy.classify(standardUnitId, typeId);
        copy.setDifficulty(difficulty, difficultySource);
        copy.essay = essay;
        return copy;
    }

    /**
     * AI 변형(설계서 5장 B "변형 문제 생성"): 독립 풀이 검산을 통과한 새 문제. 원본과 구분해 AI_VARIANT로 저장하고
     * 책·단원·유형·난이도는 원본에서 물려받는다. 원본 영역은 원본 보기용으로만 복사한다. 그림은 호출하는 쪽이 붙인다.
     * 검산을 통과했으므로 확인 필요를 붙이지 않는다(14장 2단계 결정). 답지에는 "변형" 표시가 남는다.
     */
    public Problem aiVariant(String body, List<String> choiceContents) {
        Problem copy = new Problem(type, body, textbook, grade, page, originalNumber);
        copy.originProblemId = this.id;
        choiceContents.forEach(copy::addChoice);
        regions.forEach(r -> copy.addRegion(r.getBookFileId(), r.getFilePage(), r.getPrintedPage(), r.getX(), r.getY(),
                r.getWidth(), r.getHeight()));
        copy.sourceKind = SourceKind.AI_VARIANT;
        copy.placeInBook(bookId, unitId, sectionId);
        copy.classify(standardUnitId, typeId);
        copy.setDifficulty(difficulty, difficultySource);
        copy.essay = essay;
        return copy;
    }

    /**
     * 합쳐진 문제 나누기(설계서 7장, 11-03): 선생님이 정한 자리의 뒷부분으로 새 문제를 만든다. 책·단원·유형·난이도·원본 쪽은 물려받고
     * 정답은 비운다. 보기·해설·채점 기준은 앞 문제에 남는다. 그림은 호출하는 쪽이 옮긴다.
     */
    public Problem splitOff(String secondBody) {
        String number = originalNumber == null ? null : originalNumber + "-2";
        Problem second = new Problem(type, secondBody, textbook, grade, page, number);
        regions.forEach(r -> second.addRegion(r.getBookFileId(), r.getFilePage(), r.getPrintedPage(), r.getX(), r.getY(),
                r.getWidth(), r.getHeight()));
        second.sourceKind = sourceKind;
        second.placeInBook(bookId, unitId, sectionId);
        second.classify(standardUnitId, typeId);
        second.setDifficulty(difficulty, difficultySource);
        second.essay = essay;
        // 정답지 위치·풀이 원문도 넘겨 뒤 문제에서도 고치기 창의 '정답지'를 볼 수 있게(11-08 사용자 의견)
        second.answerFileId = answerFileId;
        second.answerFilePage = answerFilePage;
        second.explanationSource = explanationSource;
        second.flag("나눈 문제: 정답과 형식을 확인해 주세요");
        return second;
    }

    // ---------- 책 등록에서 채우는 정보(설계서 5장 A) ----------

    /** 책·단원·구역 위치 */
    public void placeInBook(Long bookId, Long unitId, Long sectionId) {
        this.bookId = bookId;
        this.unitId = unitId;
        this.sectionId = sectionId;
    }

    /** 표준 단원·유형 분류(AI 또는 선생님) */
    public void classify(Long standardUnitId, Long typeId) {
        this.standardUnitId = standardUnitId;
        this.typeId = typeId;
    }

    /**
     * 난이도. 책 표시가 있으면 BOOK(출판사 설정 변환표), 없으면 AI.
     *
     * @param source BOOK / AI / TEACHER
     */
    public void setDifficulty(String difficulty, String source) {
        this.difficulty = difficulty;
        this.difficultySource = source;
    }

    public void setBookDifficulty(String bookDifficulty) {
        this.bookDifficulty = bookDifficulty;
    }

    /** @param source RULE / AI / TEACHER */
    public void markSimple(boolean simple, String source) {
        this.simple = simple;
        this.simpleSource = source;
    }

    public void markEssay(boolean essay) {
        this.essay = essay;
    }

    public void markSourceKind(SourceKind sourceKind) {
        this.sourceKind = sourceKind;
    }

    /** 하위 문항별 정답(JSON 배열). 정답지 원문의 연속된 일부만 넣는다 */
    public void setAnswers(String answersJson) {
        this.answersJson = answersJson;
    }

    /** AI가 쓴 해설 요약 */
    public void setExplanationSummary(String explanationSummary) {
        this.explanationSummary = explanationSummary;
    }

    public void setRubric(String rubric) {
        this.rubric = rubric;
    }

    /** AI 처리 기록 한 줄을 덧붙인다 */
    public void appendAiLog(String line) {
        this.aiLog = aiLog == null || aiLog.isBlank() ? line : aiLog + "\n" + line;
    }

    public void setDisplayEdits(List<DisplayEdits.Edit> edits) {
        try {
            this.displayEdits = edits.isEmpty() ? null : DISPLAY_JSON.writeValueAsString(edits);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 보정을 적용한 본문(Word·화면용). 보정할 것이 없으면 null. 범위 검사를 통과하지 못하면 적용하지 않는다 */
    public String displayMarkdown() {
        if (displayEdits == null || displayEdits.isBlank()) {
            return null;
        }
        try {
            List<DisplayEdits.Edit> edits = DISPLAY_JSON.readValue(displayEdits,
                    DISPLAY_JSON.getTypeFactory().constructCollectionType(List.class, DisplayEdits.Edit.class));
            String shown = DisplayEdits.apply(bodyMarkdown, edits);
            return DisplayEdits.onlyAllowed(bodyMarkdown, shown) ? shown : null;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return null;
        }
    }

    /** 시험지에 쓸 수 있는 문제(제외가 아님) */
    public boolean isUsable() {
        return qualityStatus != QualityStatus.EXCLUDED;
    }

    /** 정답지의 "정답 미입력 · 출처: …"에 쓰는 출처. 예: "○○문제집 중2-1 52쪽 1203번" */
    public String source() {
        StringBuilder s = new StringBuilder(textbook == null ? "" : textbook);
        if (page != null) {
            s.append(' ').append(page).append('쪽');
        }
        if (originalNumber != null && !originalNumber.isBlank()) {
            s.append(' ').append(originalNumber).append('번');
        }
        return s.toString().strip();
    }

    public Long getId() {
        return id;
    }

    public ProblemGroup getGroup() {
        return group;
    }

    public Integer getGroupOrder() {
        return groupOrder;
    }

    public Long getOriginProblemId() {
        return originProblemId;
    }

    public String getTextbook() {
        return textbook;
    }

    public String getGrade() {
        return grade;
    }

    public Integer getPage() {
        return page;
    }

    public String getOriginalNumber() {
        return originalNumber;
    }

    public ProblemType getType() {
        return type;
    }

    public String getAnswer() {
        return answer;
    }

    public AnswerStatus getAnswerStatus() {
        return answerStatus;
    }

    public String getBodyMarkdown() {
        return bodyMarkdown;
    }

    public String getSearchText() {
        return searchText;
    }

    public QualityStatus getQualityStatus() {
        return qualityStatus;
    }

    public Long getVersion() {
        return version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public List<Choice> getChoices() {
        return choices;
    }

    public List<Figure> getFigures() {
        return figures;
    }

    public List<ProblemRegion> getRegions() {
        return regions;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
    public Long getBookId() {
        return bookId;
    }

    public Long getUnitId() {
        return unitId;
    }

    public Long getSectionId() {
        return sectionId;
    }

    public Long getStandardUnitId() {
        return standardUnitId;
    }

    public Long getTypeId() {
        return typeId;
    }

    public SourceKind getSourceKind() {
        return sourceKind;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public String getDifficultySource() {
        return difficultySource;
    }

    public String getBookDifficulty() {
        return bookDifficulty;
    }

    public boolean isSimple() {
        return simple;
    }

    public String getSimpleSource() {
        return simpleSource;
    }

    public boolean isEssay() {
        return essay;
    }

    public String getAnswersJson() {
        return answersJson;
    }

    public String getExplanationSummary() {
        return explanationSummary;
    }

    public String getRubric() {
        return rubric;
    }

    public String getAiLog() {
        return aiLog;
    }

    public String getExplanationSource() {
        return explanationSource;
    }

    /** 등록 때 한 번만 쓴다(정답지 원문) */
    public void setExplanationSource(String explanationSource) {
        this.explanationSource = explanationSource == null || explanationSource.isBlank() ? null : explanationSource;
    }

    public void setAnswerSource(Long fileId, Integer filePage) {
        this.answerFileId = fileId;
        this.answerFilePage = filePage;
    }

    public Long getAnswerFileId() {
        return answerFileId;
    }

    public Integer getAnswerFilePage() {
        return answerFilePage;
    }

    public LocalDateTime getTeacherTouchedAt() {
        return teacherTouchedAt;
    }

    /** 선생님 작업(고치기·정답·이상 없음·제외·다시 쓰기·나누기·그림)에서 부른다 */
    public void markTeacherTouched() {
        this.teacherTouchedAt = LocalDateTime.now().withNano(0);
    }

    public boolean isFigureAnswer() {
        return figureAnswer;
    }

    public void markFigureAnswer() {
        this.figureAnswer = true;
    }

    public LocalDateTime getBodyCheckedAt() {
        return bodyCheckedAt;
    }

    public void markBodyChecked(LocalDateTime at) {
        this.bodyCheckedAt = at;
    }

    /** 이 AI 작업 기록이 있는지(예: "SOLVE"). 기록 한 줄은 "시각 용도 내용" */
    public boolean hasAiLog(String purpose) {
        if (aiLog == null) {
            return false;
        }
        for (String line : aiLog.split("\n")) {
            String[] parts = line.split(" ", 3);
            if (parts.length >= 2 && parts[1].equals(purpose)) {
                return true;
            }
        }
        return false;
    }
}
