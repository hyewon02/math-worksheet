package com.mathworksheet.pdf.inspect;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 한 쪽의 글자 층.
 *
 * @param page   파일 안 쪽 번호(1부터)
 * @param width  CropBox 너비(pt)
 * @param height CropBox 높이(pt)
 */
public record PageText(int page, double width, double height, List<TextLine> lines) {

    public String text() {
        return lines.stream().map(TextLine::text).collect(Collectors.joining("\n"));
    }

    /** 한글 음절 수와 ASCII 밖 다른 글자 수. 글자 층이 깨졌는지 보는 데 쓴다 */
    public LetterCount letters() {
        int hangul = 0;
        int other = 0;
        String t = text();
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= 0xAC00 && cp <= 0xD7A3) {
                hangul++;
            } else if (cp > 0xFF && Character.isLetter(cp)) {
                // Latin-1 보충(ù, Û 같은 깨진 수식 기호)은 세지 않는다. 한글이 깨진 PDF는 히브리·태국·한자 등 엉뚱한 문자로 나온다
                other++;
            }
        }
        return new LetterCount(hangul, other);
    }

    public record LetterCount(int hangul, int other) {

        public int total() {
            return hangul + other;
        }
    }
}
