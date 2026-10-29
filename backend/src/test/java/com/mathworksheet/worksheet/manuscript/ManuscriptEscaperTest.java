package com.mathworksheet.worksheet.manuscript;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ManuscriptEscaperTest {

    @Test
    void 수식_밖의_꺾쇠에만_역슬래시를_붙인다() {
        assertThat(ManuscriptEscaper.escape("<보기>에서 \\(a>0\\)이고 \\(b<1\\)"))
                .isEqualTo("\\<보기\\>에서 \\(a>0\\)이고 \\(b<1\\)");
    }

    @Test
    void 줄_수식_안도_건드리지_않는다() {
        String display = "\\[f(x)=\\begin{cases} x & (x<1) \\\\ 1 & (x \\geq 1) \\end{cases}\\] 이고 a<b";

        assertThat(ManuscriptEscaper.escape(display))
                .isEqualTo("\\[f(x)=\\begin{cases} x & (x<1) \\\\ 1 & (x \\geq 1) \\end{cases}\\] 이고 a\\<b");
    }

    @Test
    void 이미_이스케이프된_꺾쇠는_두_번_붙이지_않는다() {
        assertThat(ManuscriptEscaper.escape("\\<보기\\>")).isEqualTo("\\<보기\\>");
    }

    @Test
    void 꺾쇠가_없으면_한_글자도_바꾸지_않는다() {
        String body = "  함수 \\(f(x)\\)의  최솟값은?\n| 표 | \\(1\\) |\n::: bogi\nㄱ. 참\n:::";

        assertThat(ManuscriptEscaper.escape(body)).isEqualTo(body);
    }

    @Test
    void 정답_줄_맨_앞의_번호_표시는_닫는_기호_앞에_역슬래시를_붙여_번호_목록이_되지_않게_한다() {
        assertThat(ManuscriptEscaper.escapeLines("(1) 27개\n(2) 35개")).isEqualTo("(1\\) 27개\n(2\\) 35개");
        assertThat(ManuscriptEscaper.escapeLines("1) 3\n2. 5")).isEqualTo("1\\) 3\n2\\. 5");
    }

    @Test
    void 번호_표시가_아니거나_수식_LaTeX_표_안이면_그대로_둔다() {
        String text = "②\n\\(x=3\\)\n27개 (1)\n(1)에서 구한 값\n3.5";
        assertThat(ManuscriptEscaper.escapeLines(text)).isEqualTo(text);

        String table = "\\begin{tabular}{|c|c|}\n(1) & 30\\% \\\\\n\\end{tabular}";
        assertThat(ManuscriptEscaper.escapeLines(table)).isEqualTo(table);
    }

    @Test
    void 본문_이스케이프는_번호_표시를_건드리지_않는다() {
        assertThat(ManuscriptEscaper.escape("(1) 가")).isEqualTo("(1) 가");
    }
}
