package com.mathworksheet.pdf.inspect;

/**
 * PDF 글자 층의 한 줄 조각. 좌표는 pt 단위, CropBox 왼쪽 위가 원점(아래로 갈수록 y가 커진다).
 * Mathpix 좌표(쪽 이미지 px, 같은 원점)와 배율만 다르다. {@code height}는 글자 상자 높이라 실제 글자 크기보다 작다(실물: 7.1pt 글자가 약 3.5).
 * 글자 크기가 필요하면 {@code fontSize}(줄에서 가장 작은 글자, pt)를 쓴다. {@code trailingSpace}는 줄 끝에 공백 글자가 있었는지다
 * (진짜 띄어쓰기에서 줄이 바뀌면 남는다. {@code text}는 앞뒤 공백을 뗀 글자).
 */
public record TextLine(String text, double x, double y, double width, double height, double fontSize, boolean trailingSpace) {

    /** 글자 크기를 모르는 줄(0) */
    public TextLine(String text, double x, double y, double width, double height) {
        this(text, x, y, width, height, 0, false);
    }

    public double bottom() {
        return y + height;
    }

    public double right() {
        return x + width;
    }
}
