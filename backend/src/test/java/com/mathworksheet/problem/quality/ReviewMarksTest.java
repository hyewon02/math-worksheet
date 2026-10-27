package com.mathworksheet.problem.quality;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.quality.ReviewMarks.Mark;
import com.mathworksheet.problem.quality.ReviewMarks.Reason;

class ReviewMarksTest {

    @Test
    void 모음이_섞인_쪼개진_자모를_강조한다() {
        String text = "각 ㄴㅁㄹㅇㅢ 크기";
        assertThat(ReviewMarks.find(text)).containsExactly(new Mark(2, 7, Reason.SPLIT_JAMO));
    }

    @Test
    void 자음만_이어진_꼭짓점_이름은_강조하지_않는다() {
        assertThat(ReviewMarks.find("삼각형 ㄱㄴㄷ의 넓이")).isEmpty();
    }

    @Test
    void 겉보기는_같지만_다른_문자_코드인_첫가끝_자모를_강조한다() {
        assertThat(ReviewMarks.find("ᄀ. 첫째")).containsExactly(new Mark(0, 1, Reason.CONJOINING_JAMO));
    }
}
