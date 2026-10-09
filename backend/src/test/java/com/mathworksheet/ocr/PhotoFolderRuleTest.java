package com.mathworksheet.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.mathworksheet.ocr.service.PhotoFolderRule;
import com.mathworksheet.ocr.service.PhotoFolderRule.Guess;

class PhotoFolderRuleTest {

    @Test
    void 폴더_규칙대로면_학년과_교재명을_읽는다() {
        Guess g = PhotoFolderRule.guess(PhotoFolderRule.directories("D:\\문제사진\\중2\\쎈 중2-1\\10월 1주", false));
        assertThat(g).isEqualTo(new Guess("중2", "쎈 중2-1"));

        // 브라우저 업로드: webkitRelativePath에서 파일 이름을 뺀다
        Guess upload = PhotoFolderRule.guess(PhotoFolderRule.directories("고1/수학 기출/1회/IMG_0001.jpg", true));
        assertThat(upload).isEqualTo(new Guess("고1", "수학 기출"));
    }

    @Test
    void 규칙과_다르면_비워_둔다() {
        assertThat(PhotoFolderRule.guess(PhotoFolderRule.directories("C:\\Users\\선생님\\사진\\오늘", false)))
                .isEqualTo(new Guess(null, null));
        // 학년 폴더가 마지막이면 교재명이 없다
        assertThat(PhotoFolderRule.guess(PhotoFolderRule.directories("D:\\문제사진\\중2", false)))
                .isEqualTo(new Guess(null, null));
    }

    @Test
    void HEIC는_안내와_함께_거부하고_JPG_PNG만_받는다() {
        assertThat(PhotoFolderRule.rejection("IMG_0001.HEIC")).hasValueSatisfying(m -> assertThat(m).contains("JPG"));
        assertThat(PhotoFolderRule.rejection("메모.txt")).isPresent();
        assertThat(PhotoFolderRule.rejection("a.JPG")).isEmpty();
        assertThat(PhotoFolderRule.rejection("b.png")).isEmpty();
    }

    @Test
    void 파일명_순서는_숫자를_크기로_비교한다() {
        List<String> sorted = Stream.of("IMG_10.jpg", "IMG_2.jpg", "IMG_1.jpg", "a.jpg")
                .sorted(PhotoFolderRule.FILE_NAME_ORDER).toList();
        assertThat(sorted).containsExactly("a.jpg", "IMG_1.jpg", "IMG_2.jpg", "IMG_10.jpg");
    }

    @Test
    void 띄어쓰기만_다른_기존_교재를_찾는다() {
        List<String> existing = List.of("쎈 중2-1", "개념원리 수학(상)");
        assertThat(PhotoFolderRule.similarTextbook("쎈중2-1", existing)).hasValue("쎈 중2-1");
        assertThat(PhotoFolderRule.similarTextbook("쎈 중2-1", existing)).isEmpty();
        assertThat(PhotoFolderRule.similarTextbook("RPM", existing)).isEmpty();
    }
}
