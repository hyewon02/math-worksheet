package com.mathworksheet.pdf.inspect;

/**
 * PDF 글자 층의 한 줄 조각. 좌표는 pt 단위, CropBox 왼쪽 위가 원점(아래로 갈수록 y가 커진다).
 * Mathpix 좌표(쪽 이미지 px, 같은 원점)와 배율만 다르다.
 */
public record TextLine(String text, double x, double y, double width, double height) {

    public double bottom() {
        return y + height;
    }

    public double right() {
        return x + width;
    }
}
