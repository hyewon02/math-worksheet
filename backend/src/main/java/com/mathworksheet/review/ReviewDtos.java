package com.mathworksheet.review;

import java.time.LocalDateTime;
import java.util.List;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.split.Box;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 검수 API의 요청·응답 */
public final class ReviewDtos {

    private ReviewDtos() {
    }

    /**
     * 원본 사진에서 강조할 영역.
     *
     * @param groupStem  공통 지문 영역(하위 문제를 볼 때 함께 강조)
     * @param downscaled 원본을 줄여 보관 중(다시 자르면 화질이 떨어질 수 있음)
     */
    public record RegionView(Long imageId, String imageUrl, Integer imageWidth, Integer imageHeight, Box box,
                             boolean groupStem, boolean downscaled) {
    }

    /**
     * 넣은 그림. 본문에는 {@code [그림:marker]}로 들어간다.
     *
     * @param groupStem 공통 지문 묶음의 그림
     * @param inBody    본문(공통 지문 포함)에 표시가 있는지. false면 넣어 두고 안 쓰는 그림
     */
    public record AttachedFigure(String marker, String url, int displayWidth, boolean groupStem, boolean inBody,
                                 FigureRecipe recipe) {
    }

    /**
     * 그림 넣기·바꾸기 결과.
     *
     * @param version 그림이 바뀌어 올라간 문제 version. 화면은 이 값으로 이어서 저장한다
     */
    public record FigureResult(String marker, String url, int displayWidth, boolean groupStem, Long version) {
    }

    /** 원본 사진에서 잘라내기 */
    public record CropRequest(@NotNull(message = "version이 필요합니다.") Long version,
                              @NotNull(message = "사진을 골라 주세요.") Long imageId,
                              @NotNull(message = "그림 영역을 지정해 주세요.") Box box,
                              Integer displayWidth, boolean groupStem, boolean cleanup) {
    }

    public record FigureChange(@NotNull(message = "version이 필요합니다.") Long version, Integer displayWidth) {
    }

    /** 손질 저장. recipe가 비어 있으면 처음 그림으로 되돌린다 */
    public record FigureEdit(@NotNull(message = "version이 필요합니다.") Long version, FigureRecipe recipe) {
    }

    /** 사진 위 표시: 그림 추천 영역, 신뢰도 낮은 줄 */
    public record LineHint(Long imageId, Box box, String text, double confidence) {
    }

    /**
     * 글자 강조. field는 "body", "choice1"~"choice5", "groupStem"
     */
    public record TextMark(String field, int start, int end, ReviewMarks.Reason reason) {
    }

    public record GroupView(Long id, Long version, String stemMarkdown, Integer order, int memberCount) {
    }

    /**
     * 검수 화면 ② 문제별 단계에 필요한 것 전부.
     *
     * @param lowConfidence Mathpix 줄 신뢰도 0.9 미만(밑줄. 오류의 약 73%를 덮음)
     * @param failedMath    시험 변환에서 Word 수식으로 바꾸지 못한 수식(빨갛게)
     * @param notices       확인 안내: 보기를 (1)~(5)로 인식함, 보기 개수, 번호 없음 등
     */
    public record ReviewView(Long id, Long version, ReviewStatus status, String holdMemo, ProblemType type,
                             String textbook, String grade, Integer page, String originalNumber, String bodyMarkdown,
                             List<String> choices, boolean imageChoices, String answer, AnswerStatus answerStatus,
                             List<String> tags,
                             GroupView group, List<RegionView> regions, List<LineHint> figures,
                             List<AttachedFigure> attachedFigures,
                             List<LineHint> lowConfidence, List<TextMark> marks, List<String> failedMath,
                             List<String> notices) {
    }

    /**
     * 검수 화면의 저장·검수 완료 요청. 본문은 선생님이 고친 그대로 저장한다.
     *
     * @param version            화면이 불러온 문제 version(다르면 409 "다른 분이 먼저 수정했습니다")
     * @param answerLater        "나중에 입력"
     * @param groupStem          묶음 문제의 공통 지문(고쳤을 때만)
     * @param groupVersion       공통 지문을 고칠 때 화면이 불러온 묶음 version
     * @param confirmChoiceCount 객관식 보기가 4~5개가 아니어도 검수 완료(경고를 보고 확인함)
     * @param imageChoices       그림형 보기: choices의 1번이 [그림:…], 나머지는 빈칸(보기 개수만)
     */
    public record ReviewEdit(@NotNull(message = "version이 필요합니다.") Long version,
                             @NotNull(message = "유형을 골라 주세요.") ProblemType type,
                             @NotNull(message = "본문이 필요합니다.") String bodyMarkdown,
                             @Size(max = 5, message = "보기는 5개까지 넣을 수 있습니다.") List<String> choices,
                             String answer, boolean answerLater, Integer page,
                             List<@Size(max = 50, message = "태그는 50자까지 쓸 수 있습니다.") String> tags,
                             String groupStem, Long groupVersion, boolean confirmChoiceCount, boolean imageChoices) {
    }

    public record HoldRequest(@NotNull(message = "version이 필요합니다.") Long version,
                              @Size(max = 1000, message = "메모는 1000자까지 쓸 수 있습니다.") String memo) {
    }

    /**
     * 검수 완료 결과. 화면은 결과를 기다리지 않고 다음 문제로 넘어가도 된다.
     *
     * @param nextId 다음 검수 대기 문제(없으면 null)
     */
    public record CompleteResult(Long id, ReviewStatus status, List<String> failedMath, Long nextId) {
    }

    /** 작업 현황 목록 한 줄 */
    public record ReviewSummary(Long id, ReviewStatus status, String textbook, String originalNumber, String preview,
                                String holdMemo, LocalDateTime updatedAt) {
    }
}
