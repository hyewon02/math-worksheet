package com.mathworksheet.problem.service;

import java.util.List;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.domain.SourceKind;

import jakarta.validation.constraints.NotNull;

/** 문제은행 API의 요청·응답 */
public final class ProblemDtos {

    private ProblemDtos() {
    }

    /**
     * 문제은행 검색 조건(설계서 7장 "문제은행"). 모두 선택 사항.
     *
     * @param answerMissing true면 정답 미입력 문제만
     * @param q             본문 검색어. 띄어쓰기와 LaTeX 명령어는 무시한다
     * @param bookId        책(v2 등록 책)
     * @param unitId        책 단원
     * @param typeId        풀이 유형
     * @param difficulty    하·중·상
     * @param variants      true면 변형 문제도 보인다(기본은 원본만)
     */
    public record SearchCondition(String textbook, String grade, ProblemType type, QualityStatus status,
                                  Boolean answerMissing, String q, Long bookId, Long unitId, Long typeId, String difficulty,
                                  Boolean variants) {

        public SearchCondition(String textbook, String grade, ProblemType type, QualityStatus status, Boolean answerMissing, String q) {
            this(textbook, grade, type, status, answerMissing, q, null, null, null, null, null);
        }
    }

    /**
     * 정답 수정. later=true면 "나중에 입력".
     *
     * @param version 화면이 불러온 문제의 version. 그 사이 다른 선생님이 고쳤으면 409
     */
    public record AnswerUpdate(String answer, boolean later, @NotNull(message = "version이 필요합니다.") Long version) {
    }

    /**
     * 문제 고치기 팝업(설계서 7장)의 저장. 본문·보기·정답·해설 요약·채점 기준을 한 번에 저장한다.
     *
     * @param choices     보기 내용(번호 기호 없이). 객관식이 아니면 빈 목록
     * @param answer      정답. 하위 문항은 "(1) 27개 (2) 35개"처럼 한 칸에. answerLater면 무시
     * @param version     화면이 불러온 version. 그 사이 다른 선생님이 고쳤으면 409
     */
    public record ProblemEdit(@NotNull(message = "version이 필요합니다.") Long version, @NotNull(message = "유형이 필요합니다.") ProblemType type,
                              @NotNull(message = "본문이 필요합니다.") String bodyMarkdown, List<String> choices, String answer,
                              boolean answerLater, String explanationSummary, String rubric) {
    }

    /**
     * 합쳐진 문제 나누기. 앞뒤를 이으면 저장된 본문과 같아야 한다.
     *
     * @param version 화면이 불러온 version
     */
    public record ProblemSplit(@NotNull(message = "version이 필요합니다.") Long version, String first, String second) {
    }

    /**
     * 문제 고르기 화면의 칩 숫자. 다른 조건은 그대로 두고 해당 칸만 바꿔 센다.
     *
     * @param total      품질 상태 조건 없이(정상 + 확인 필요)
     * @param check      확인 필요
     * @param excluded   제외
     * @param types      형식별
     * @param difficulty 하·중·상별
     */
    public record Facets(long total, long check, long excluded, java.util.Map<ProblemType, Long> types,
                         java.util.Map<String, Long> difficulty) {
    }

    /** @param failedMath Word 수식으로 바뀌지 않는 수식(저장은 하고 확인 필요로 표시) */
    public record EditResult(ProblemView problem, List<String> failedMath, String warning) {
    }

    /** 원본 쪽: 책 파일과 파일 안 쪽 번호, 그림 주소 */
    public record SourceView(Long bookFileId, Integer filePage, Integer printedPage, String imageUrl) {
    }

    public record ChoiceView(int number, String contentMarkdown, boolean imageType) {
    }

    /** @param originalWidthCm 원래 인쇄 크기(되돌릴 수 있으면) */
    public record FigureView(String marker, String url, int displayWidth, Double widthCm, Double originalWidthCm) {
    }

    public record GroupView(Long id, String stemMarkdown, List<FigureView> figures) {
    }

    public record ProblemView(Long id, Long version, ProblemType type, String textbook, String grade, Integer page,
                              String originalNumber, String bodyMarkdown, List<ChoiceView> choices, String answer,
                              AnswerStatus answerStatus, QualityStatus qualityStatus, List<String> qualityReasons, GroupView group, Integer groupOrder,
                              List<FigureView> figures, Long originProblemId, String explanationSummary, String rubric,
                              String difficulty, boolean essay, boolean simple, SourceKind sourceKind, SourceView source,
                              Long bookId, Long unitId, Long typeId, String displayMarkdown,
                              String explanationSource, SourceView answerSource, boolean figureAnswer) {

        public static ProblemView of(Problem p) {
            GroupView group = p.getGroup() == null ? null : new GroupView(p.getGroup().getId(),
                    p.getGroup().getStemMarkdown(),
                    p.getGroup().getFigures().stream().map(ProblemView::figure).toList());
            return new ProblemView(p.getId(), p.getVersion(), p.getType(), p.getTextbook(), p.getGrade(), p.getPage(),
                    p.getOriginalNumber(), p.getBodyMarkdown(),
                    p.getChoices().stream().map(c -> new ChoiceView(c.getNumber(), c.getContentMarkdown(), c.isImageType())).toList(),
                    p.getAnswer(), p.getAnswerStatus(),
                    p.getQualityStatus(), p.qualityReasonList(),
                    group, p.getGroupOrder(),
                    p.getFigures().stream().map(ProblemView::figure).toList(),
                    p.getOriginProblemId(), p.getExplanationSummary(), p.getRubric(), p.getDifficulty(), p.isEssay(),
                    p.isSimple(), p.getSourceKind(), source(p), p.getBookId(), p.getUnitId(), p.getTypeId(), p.displayMarkdown(),
                    p.getExplanationSource(), answerSource(p), p.isFigureAnswer());
        }

        /** 정답지 그 쪽(정답 파일 안 쪽). 11-07 전에 등록한 책은 없다 */
        private static SourceView answerSource(Problem p) {
            if (p.getAnswerFileId() == null || p.getAnswerFilePage() == null) {
                return null;
            }
            return new SourceView(p.getAnswerFileId(), p.getAnswerFilePage(), null,
                    "/api/book-files/" + p.getAnswerFileId() + "/pages/" + p.getAnswerFilePage());
        }

        private static SourceView source(Problem p) {
            return p.getRegions().stream().filter(r -> r.getBookFileId() != null && r.getFilePage() != null).findFirst()
                    .map(r -> new SourceView(r.getBookFileId(), r.getFilePage(), r.getPrintedPage(),
                            "/api/book-files/" + r.getBookFileId() + "/pages/" + r.getFilePage()))
                    .orElse(null);
        }

        private static FigureView figure(com.mathworksheet.problem.domain.Figure f) {
            return new FigureView(f.getMarker(), "/api/figures/" + f.getMarker(), f.getDisplayWidth(), f.getWidthCm(), f.getOriginalWidthCm());
        }
    }
}
