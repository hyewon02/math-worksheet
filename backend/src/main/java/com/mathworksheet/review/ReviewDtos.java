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

    /** 원본 사진에서 강조할 영역 */
    public record RegionView(Long imageId, String imageUrl, Integer imageWidth, Integer imageHeight, Box box) {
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
                             List<String> choices, String answer, AnswerStatus answerStatus, List<String> tags,
                             GroupView group, List<RegionView> regions, List<LineHint> figures,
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
     */
    public record ReviewEdit(@NotNull(message = "version이 필요합니다.") Long version,
                             @NotNull(message = "유형을 골라 주세요.") ProblemType type,
                             @NotNull(message = "본문이 필요합니다.") String bodyMarkdown,
                             @Size(max = 5, message = "보기는 5개까지 넣을 수 있습니다.") List<String> choices,
                             String answer, boolean answerLater, Integer page,
                             List<@Size(max = 50, message = "태그는 50자까지 쓸 수 있습니다.") String> tags,
                             String groupStem, Long groupVersion, boolean confirmChoiceCount) {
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
