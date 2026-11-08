package com.mathworksheet.worksheet.domain;

import java.util.List;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;

/**
 * 문제지에 담을 때 복사해 두는 문제 내용(설계서 6장 "스냅샷과 갱신"). 문제은행에서 문제가 바뀌거나 지워져도
 * 저장된 문제지는 이 스냅샷으로 만들 당시 그대로 다시 내려받을 수 있다.
 *
 * @param version  스냅샷을 뜰 때의 문제 version. 현재 version과 다르면 "수정됨"
 * @param source   출처(교재 쪽 번호). 정답 미입력 표시에 쓴다
 * @param group    묶음 문제면 공통 지문, 아니면 null
 * @param difficulty         난이도(하/중/상). 없으면 null(원고에서는 "중"으로 본다)
 * @param explanationSummary 해설 요약(AI가 씀, 정답지에만 나옴). 없으면 null
 * @param rubric             서술형 채점 기준(정답지 원문 또는 AI가 씀, 정답지에만 나옴). 없으면 null
 * @param variant            변형 문제(AI 변형·선생님 변형). 정답지 번호 옆에 "변형"을 붙인다
 * @param answerNote         글 정답이 없을 때 답지에 적을 안내(그림으로 답하는 문제). 없으면 null
 * <p>
 * 하위 문항별 정답은 {@code answer} 글자 그대로("(1) …" 한 줄씩)다. 뒤 네 칸은 v2 4단계에 더했고,
 * 예전 스냅샷 JSON에는 없으므로 읽을 때 null/false가 된다({@link ProblemSnapshotConverter}).
 */
public record ProblemSnapshot(
        Long problemId,
        long version,
        ProblemType type,
        String bodyMarkdown,
        List<ChoiceSnapshot> choices,
        String answer,
        AnswerStatus answerStatus,
        String source,
        List<FigureSnapshot> figures,
        GroupSnapshot group,
        String difficulty,
        String explanationSummary,
        String rubric,
        boolean variant,
        String displayMarkdown,
        String answerNote) {

    /** 정답 안내가 없는 스냅샷(11-08 전) */
    public ProblemSnapshot(Long problemId, long version, ProblemType type, String bodyMarkdown, List<ChoiceSnapshot> choices,
                           String answer, AnswerStatus answerStatus, String source, List<FigureSnapshot> figures,
                           GroupSnapshot group, String difficulty, String explanationSummary, String rubric, boolean variant,
                           String displayMarkdown) {
        this(problemId, version, type, bodyMarkdown, choices, answer, answerStatus, source, figures, group, difficulty,
                explanationSummary, rubric, variant, displayMarkdown, null);
    }

    /** 표시 보정이 없는 스냅샷 */
    public ProblemSnapshot(Long problemId, long version, ProblemType type, String bodyMarkdown, List<ChoiceSnapshot> choices,
                           String answer, AnswerStatus answerStatus, String source, List<FigureSnapshot> figures,
                           GroupSnapshot group, String difficulty, String explanationSummary, String rubric, boolean variant) {
        this(problemId, version, type, bodyMarkdown, choices, answer, answerStatus, source, figures, group, difficulty,
                explanationSummary, rubric, variant, null);
    }

    /** 난이도·해설·채점 기준이 없는 원본 문제 스냅샷(예전 방식) */
    public ProblemSnapshot(Long problemId, long version, ProblemType type, String bodyMarkdown, List<ChoiceSnapshot> choices,
                           String answer, AnswerStatus answerStatus, String source, List<FigureSnapshot> figures,
                           GroupSnapshot group) {
        this(problemId, version, type, bodyMarkdown, choices, answer, answerStatus, source, figures, group,
                null, null, null, false);
    }

    public record ChoiceSnapshot(int number, String contentMarkdown, boolean imageType) {
    }

    /**
     * @param filePath     이미지 저장소 기준 상대 경로
     * @param displayWidth 단 너비 대비 %
     * @param widthCm      인쇄 너비(cm). 있으면 먼저 쓴다. 예전 문제지의 스냅샷에는 없다(null)
     */
    public record FigureSnapshot(String marker, String filePath, int displayWidth, Double widthCm) {

        public FigureSnapshot(String marker, String filePath, int displayWidth) {
            this(marker, filePath, displayWidth, null);
        }
    }

    public record GroupSnapshot(Long groupId, long version, String stemMarkdown, List<FigureSnapshot> figures) {
    }

    public boolean answerEntered() {
        return answerStatus == AnswerStatus.ENTERED && answer != null && !answer.isBlank();
    }
}
