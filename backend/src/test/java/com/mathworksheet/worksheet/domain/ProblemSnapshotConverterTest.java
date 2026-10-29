package com.mathworksheet.worksheet.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.SourceKind;
import com.mathworksheet.worksheet.service.SnapshotFactory;

class ProblemSnapshotConverterTest {

    final ProblemSnapshotConverter converter = new ProblemSnapshotConverter();

    @Test
    void 난이도_해설_칸이_없던_예전_스냅샷도_읽히고_새_칸은_비어_있다() {
        String old = """
                {"problemId":3,"version":2,"type":"SHORT","bodyMarkdown":"본문","choices":[],"answer":"4",
                 "answerStatus":"ENTERED","source":"교재 1쪽","figures":[],"group":null}""";

        ProblemSnapshot s = converter.convertToEntityAttribute(old);

        assertThat(s.bodyMarkdown()).isEqualTo("본문");
        assertThat(s.answer()).isEqualTo("4");
        assertThat(s.difficulty()).isNull();
        assertThat(s.explanationSummary()).isNull();
        assertThat(s.rubric()).isNull();
        assertThat(s.variant()).isFalse();
    }

    @Test
    void 새_칸을_저장하고_그대로_다시_읽는다() {
        ProblemSnapshot s = new ProblemSnapshot(1L, 0, ProblemType.ESSAY, "본문", List.of(), "(1) 27개\n(2) 35개",
                AnswerStatus.ENTERED, "", List.of(), null, "상", "요약", "식 세우기 - 40%", true);

        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(s))).isEqualTo(s);
    }

    @Test
    void 스냅샷에_난이도_해설_채점_기준_변형_여부를_담는다() {
        Problem p = new Problem(ProblemType.ESSAY, "본문", "교재", "중1", 10, "3");
        p.setDifficulty("상", "BOOK");
        p.setExplanationSummary("요약");
        p.setRubric("식 세우기 - 40%");
        org.springframework.test.util.ReflectionTestUtils.setField(p, "version", 0L);   // 저장 전이라 version이 비어 있다
        SnapshotFactory factory = new SnapshotFactory();

        ProblemSnapshot original = factory.of(p);
        assertThat(original.difficulty()).isEqualTo("상");
        assertThat(original.explanationSummary()).isEqualTo("요약");
        assertThat(original.rubric()).isEqualTo("식 세우기 - 40%");
        assertThat(original.variant()).isFalse();

        p.markSourceKind(SourceKind.AI_VARIANT);
        assertThat(factory.of(p).variant()).isTrue();
    }
}
