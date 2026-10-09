package com.mathworksheet.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.mathworksheet.split.BodyCutter.Cut;
import com.mathworksheet.split.BodyCutter.Piece;
import com.mathworksheet.split.SplitDraftContent.Item;
import com.mathworksheet.split.SplitDraftContent.Kind;

class RegionProposerTest {

    final AtomicInteger keys = new AtomicInteger();

    List<Item> propose(OcrPage page) {
        return new RegionProposer().propose(7L, page, () -> "k" + keys.incrementAndGet());
    }

    static Cut cut(Item item, OcrPage page) {
        return BodyCutter.cut(List.of(new Piece(7L, page, item.regions().stream().map(SplitDraftContent.Region::box).toList())),
                item.kind() == Kind.STEM);
    }

    @Test
    void 문제마다_줄을_감싸는_영역을_추천하고_본문에서_번호를_떼어_원번호로_옮긴다() {
        OcrPage page = MathpixFixture.page(1000, 1400)
                .pageInfo("쪽 12", 800, 20, 100, 30)
                .text("\n04 삼각형의 넓이는?", 100, 100, 600, 30)
                .text("\n(단, 단위는 cm)", 100, 140, 300, 30)
                .text("\n\n05. 다음 식의 값은?", 100, 300, 600, 30)
                .parse();

        List<Item> items = propose(page);

        assertThat(items).extracting(Item::number).containsExactly("04", "05");
        assertThat(items.get(0).regions()).hasSize(1);
        Box first = items.get(0).regions().get(0).box();
        assertThat(first.y()).isLessThanOrEqualTo(100);
        assertThat(first.bottom()).isGreaterThanOrEqualTo(170).isLessThan(300);

        Cut c = cut(items.get(0), page);
        assertThat(c.body()).isEqualTo("삼각형의 넓이는?\n(단, 단위는 cm)");
        assertThat(c.number()).isEqualTo("04");
        assertThat(c.removed()).isEqualTo("04 ");
        assertThat(cut(items.get(1), page).body()).isEqualTo("다음 식의 값은?");
    }

    @Test
    void 줄이_위로_되돌아가면_다른_단으로_보고_영역을_둘로_나눈다() {
        OcrPage page = MathpixFixture.page(1200, 1600)
                .text("\n1 왼쪽 단 끝의 문제", 50, 1300, 500, 30)
                .text("\n이어지는 줄", 50, 1340, 500, 30)
                .text("\n오른쪽 단 맨 위로 이어짐", 650, 100, 500, 30)
                .parse();

        Item item = propose(page).get(0);

        assertThat(item.regions()).hasSize(2);
        assertThat(cut(item, page).body()).isEqualTo("왼쪽 단 끝의 문제\n이어지는 줄\n오른쪽 단 맨 위로 이어짐");
    }

    @Test
    void 첫_번호_앞_줄은_번호_없는_항목으로_두고_번호가_없으면_사진_전체가_한_문제다() {
        OcrPage continued = MathpixFixture.page(1000, 1400)
                .text("앞 사진에서 이어진 줄", 100, 50, 500, 30)
                .text("\n\n07 새 문제", 100, 300, 500, 30)
                .parse();
        assertThat(propose(continued)).extracting(Item::number).containsExactly(null, "07");

        OcrPage single = MathpixFixture.page(1000, 1400)
                .text("다음 식을 간단히 하시오.", 100, 50, 500, 30)
                .parse();
        List<Item> one = propose(single);
        assertThat(one).hasSize(1);
        assertThat(cut(one.get(0), single).body()).isEqualTo("다음 식을 간단히 하시오.");
    }

    @Test
    void 묶음_번호_뒤의_문제는_묶음에_넣는다() {
        OcrPage page = MathpixFixture.page(1000, 1400)
                .text("[1~2] 다음 표를 보고 물음에 답하시오.", 100, 50, 700, 30)
                .text("\n1 평균을 구하시오.", 100, 200, 500, 30)
                .text("\n2 중앙값을 구하시오.", 100, 350, 500, 30)
                .text("\n3 다른 문제", 100, 500, 500, 30)
                .parse();

        List<Item> items = propose(page);

        assertThat(items).extracting(Item::kind).containsExactly(Kind.STEM, Kind.PROBLEM, Kind.PROBLEM, Kind.PROBLEM);
        String stem = items.get(0).key();
        assertThat(items).extracting(Item::groupKey).containsExactly(null, stem, stem, null);
        assertThat(cut(items.get(0), page).body()).isEqualTo("다음 표를 보고 물음에 답하시오.");
    }

    @Test
    void 그림은_줄_순서와_상관없이_가장_가까운_문제에_붙인다() {
        OcrPage page = MathpixFixture.page(1000, 1400)
                .text("\n1 그림의 넓이는?", 100, 100, 500, 30)
                .text("\n\n2 다른 문제", 100, 600, 500, 30)
                .diagram(150, 160, 300, 200)
                .parse();

        List<Item> items = propose(page);

        assertThat(items.get(0).regions()).hasSize(2);
        assertThat(items.get(1).regions()).hasSize(1);
    }

    @Test
    void 사진_두_장에_걸친_문제는_사진_순서대로_잇는다() {
        OcrPage a = MathpixFixture.page(1000, 1400).text("\n09 앞부분", 100, 1300, 500, 30).parse();
        OcrPage b = MathpixFixture.page(1000, 1400).text("뒷부분", 100, 50, 500, 30).parse();

        Cut c = BodyCutter.cut(List.of(new Piece(1L, a, List.of(new Box(0, 1290, 1000, 60))),
                new Piece(2L, b, List.of(new Box(0, 40, 1000, 60)))), false);

        assertThat(c.body()).isEqualTo("앞부분\n뒷부분");
        assertThat(c.number()).isEqualTo("09");
    }

    @Test
    void 글자를_못_읽은_상자를_찾는다() {
        OcrPage page = MathpixFixture.page(1000, 1400)
                .text("\n1 읽은 줄", 100, 100, 500, 30)
                .unread(100, 400, 600, 200)
                .parse();

        assertThat(page.unreadBoxes()).containsExactly(new Box(100, 400, 600, 200));
        assertThat(page.consistent()).isTrue();
    }
}
