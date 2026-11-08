package com.mathworksheet.problem.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.check.AnswerCompare;
import com.mathworksheet.common.ApiException;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.quality.TrialConverter;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.ProblemDtos.EditResult;
import com.mathworksheet.problem.service.ProblemDtos.ProblemEdit;
import com.mathworksheet.problem.service.ProblemDtos.ProblemView;
import com.mathworksheet.worksheet.pandoc.PandocException;
import com.mathworksheet.worksheet.service.SnapshotFactory;

/**
 * 문제 고치기 팝업(설계서 7장). 원본 본문·보기가 바뀌는 유일한 곳이다(절대 원칙 1): 선생님이 보낸 글자를 그대로 저장하고,
 * 코드가 정리·보정하지 않는다. 본문·보기가 바뀌면 시험 변환으로 Word 수식이 되는지 보고, 안 되면 저장은 하되 확인 필요로 둔다.
 */
@Service
public class ProblemEditService {

    private static final Logger log = LoggerFactory.getLogger(ProblemEditService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    static final String CONVERT_ERROR = "수식 변환 오류";

    private final ProblemRepository problems;
    private final TrialConverter trial;
    private final SnapshotFactory snapshots;

    public ProblemEditService(ProblemRepository problems, TrialConverter trial, SnapshotFactory snapshots) {
        this.problems = problems;
        this.trial = trial;
        this.snapshots = snapshots;
    }

    @Transactional
    public EditResult edit(Long id, ProblemEdit request) {
        Problem p = problems.findById(id).orElseThrow(() -> ApiException.notFound("문제를 찾을 수 없습니다."));
        if (!Objects.equals(p.getVersion(), request.version())) {
            throw ApiException.conflict();
        }
        List<String> choices = request.type() == ProblemType.CHOICE && request.choices() != null ? request.choices() : List.of();
        if (request.bodyMarkdown().isBlank()) {
            throw ApiException.badRequest("본문을 입력해 주세요.");
        }
        if (choices.stream().anyMatch(c -> c == null || c.isBlank())) {
            throw ApiException.badRequest("비어 있는 보기가 있습니다.");
        }
        boolean contentChanged = p.edit(request.type(), request.bodyMarkdown(), choices, p.getPage(),
                choices.equals(p.getChoices().stream().map(c -> c.getContentMarkdown()).toList()) && p.hasImageChoices());
        p.markEssay(request.type() == ProblemType.ESSAY);
        p.markTeacherTouched();

        if (request.answerLater()) {
            p.answerLater();
            p.setAnswers(null);
        } else {
            p.enterAnswer(request.answer());
            p.setAnswers(json(AnswerCompare.parts(p.getAnswer())));
        }
        p.setExplanationSummary(blankToNull(request.explanationSummary()));
        p.setRubric(blankToNull(request.rubric()));
        p.touch();
        problems.flush();

        List<String> failed = List.of();
        String warning = null;
        if (contentChanged) {
            try {
                failed = trial.convert(snapshots.of(p)).failedMath();
                if (failed.isEmpty()) {
                    p.resolve(CONVERT_ERROR);
                } else {
                    p.markConvertError();
                }
            } catch (PandocException e) {
                log.warn("고치기 뒤 시험 변환 실패(문제 {}): {}", id, e.getMessage());
                warning = "Word 변환 시험을 하지 못했습니다. 문제지를 만들 때 다시 확인합니다.";
            }
            problems.flush();
        }
        return new EditResult(ProblemView.of(p), failed, warning);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
