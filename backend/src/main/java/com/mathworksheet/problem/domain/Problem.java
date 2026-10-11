package com.mathworksheet.problem.domain;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import com.mathworksheet.common.ApiException;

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
import jakarta.persistence.JoinTable;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * 검수본 문제(설계서 6장). OCR 원문(OcrResult)과 분리되어 있으며, 본문은 검수 화면에서 사람이 고칠 때만 바뀐다.
 * 여러 선생님이 동시에 고칠 수 있어 {@code @Version} 낙관적 잠금을 건다.
 */
@Entity
@Table(name = "problem")
public class Problem {

    private static final Pattern CHOICE_ANSWER = Pattern.compile("[①②③④⑤]");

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
    @Column(name = "review_status", nullable = false, length = 20)
    private ReviewStatus reviewStatus;

    @Column(name = "hold_memo", length = 1000)
    private String holdMemo;

    @Version
    private Long version;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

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

    @ManyToMany
    @JoinTable(name = "problem_tag",
            joinColumns = @JoinColumn(name = "problem_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id"))
    private Set<Tag> tags = new LinkedHashSet<>();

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
        this.reviewStatus = ReviewStatus.REVIEW_PENDING;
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

    public void addTag(Tag tag) {
        tags.add(tag);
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

    public void addRegion(Long sourceImageId, int x, int y, int width, int height) {
        regions.add(new ProblemRegion(this, sourceImageId, x, y, width, height, regions.size() + 1));
    }

    // ---------- 검수(설계서 5장 4단계) ----------

    /**
     * 검수 화면의 저장. 본문은 사람이 고친 그대로 저장한다(정리·보정하지 않음).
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

    public void replaceTags(Set<Tag> newTags) {
        tags.clear();
        tags.addAll(newTags);
    }

    /** 판단이 안 서는 문제는 보류와 한 줄 메모를 남긴다. 누구든 이어서 처리한다 */
    public void hold(String memo) {
        requireReviewable();
        this.reviewStatus = ReviewStatus.ON_HOLD;
        this.holdMemo = memo == null ? null : memo.strip();
    }

    /** 시험 변환에서 Word 수식으로 바꿀 수 없는 수식이 나옴. 고칠 때까지 문제은행에 담을 수 없다 */
    public void markConvertError() {
        this.reviewStatus = ReviewStatus.CONVERT_ERROR;
    }

    public boolean isUnderReview() {
        return reviewStatus == ReviewStatus.REVIEW_PENDING || reviewStatus == ReviewStatus.ON_HOLD
                || reviewStatus == ReviewStatus.CONVERT_ERROR;
    }

    private void requireReviewable() {
        if (!isUnderReview()) {
            throw ApiException.badRequest("이미 검수를 마친 문제입니다.");
        }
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

    /** 검수 완료 + 시험 변환 통과. 3단계(검수 화면)에서 시험 변환 결과로 호출한다 */
    public void completeReview() {
        this.reviewStatus = ReviewStatus.DONE;
    }

    // ---------- 조회 ----------

    // ---------- 변형 문제·휴지통(설계서 6장) ----------

    /**
     * "복제해서 변형": 원본을 가리키는 새 문제(검수 대기). 본문·보기·태그·사진 영역을 복사하고 정답은 비운다
     * (숫자를 바꾼 문제는 정답을 새로 입력해야 한다). 그림·묶음은 호출하는 쪽이 복사해 붙인다.
     *
     * @param body 그림 표시 이름을 새 그림 이름으로 바꾼 본문(글자 내용은 원본과 같다)
     */
    public Problem variant(String body, List<String> choiceContents) {
        Problem copy = new Problem(type, body, textbook, grade, page, originalNumber);
        copy.originProblemId = this.id;
        choiceContents.forEach(copy::addChoice);
        copy.tags.addAll(tags);
        regions.forEach(r -> copy.addRegion(r.getSourceImageId(), r.getX(), r.getY(), r.getWidth(), r.getHeight()));
        return copy;
    }

    /** 휴지통으로. 30일 뒤 실제로 지운다. 담긴 문제지는 스냅샷으로 그대로 다시 만들 수 있다 */
    public void moveToTrash(LocalDateTime now) {
        if (deletedAt != null) {
            throw ApiException.badRequest("이미 휴지통에 있는 문제입니다.");
        }
        this.deletedAt = now;
    }

    public void restore() {
        if (deletedAt == null) {
            throw ApiException.badRequest("휴지통에 있는 문제가 아닙니다.");
        }
        this.deletedAt = null;
    }

    /** 원본이 실제로 지워지면 변형 문제의 원본 표시를 끊는다(외래 키) */
    public void forgetOrigin() {
        this.originProblemId = null;
    }

    public boolean isInBank() {
        return reviewStatus == ReviewStatus.DONE && deletedAt == null;
    }

    /** 정답지의 "정답 미입력 · 출처: …"에 쓰는 출처. 예: "쎈 중2-1 52쪽 1203번" */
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

    public ReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public Long getVersion() {
        return version;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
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

    public Set<Tag> getTags() {
        return tags;
    }

    public List<ProblemRegion> getRegions() {
        return regions;
    }

    public String getHoldMemo() {
        return holdMemo;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
