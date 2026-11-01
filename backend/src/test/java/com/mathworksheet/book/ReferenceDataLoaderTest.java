package com.mathworksheet.book;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;
import com.mathworksheet.book.service.ReferenceDataLoader;

@SpringBootTest
class ReferenceDataLoaderTest {

    @Autowired
    ReferenceDataLoader loader;

    @Autowired
    StandardUnitRepository standardUnits;

    @Autowired
    PublisherRepository publishers;

    @Test
    void 앱이_켜지면_표준_단원과_기본_출판사_설정을_한_번만_넣는다() throws Exception {
        long before = standardUnits.count();
        assertThat(loader.smallUnitNames(1)).contains("다각형", "원과 부채꼴", "삼각형의 합동");
        assertThat(publishers.findByName(ReferenceDataLoader.DEFAULT_PUBLISHER)).isPresent();

        loader.run(null);
        assertThat(standardUnits.count()).isEqualTo(before);
    }

    @Test
    void 중1부터_중3까지_학기_순서대로_들어간다() {
        assertThat(loader.smallUnitNames(2)).contains("연립일차방정식의 풀이", "피타고라스 정리");
        assertThat(loader.smallUnitNames(3)).contains("근의 공식", "원주각");
        java.util.List<String> grade1 = loader.smallUnitNames(1);
        // 1학기(소인수분해) → 2학기(도형 → 통계)
        assertThat(grade1.indexOf("소인수분해")).isLessThan(grade1.indexOf("다각형"));
        assertThat(grade1.indexOf("다각형")).isLessThan(grade1.indexOf("도수분포표"));
    }

    @Test
    void 목록에_새_단원이_생기면_있는_단원은_두고_새것만_더한다() throws Exception {
        // 예전 목록으로 만든 DB: 통계 중단원이 없던 상태를 흉내 낸다(문제·유형이 연결되지 않은 단원이라 지울 수 있음)
        var stats = standardUnits.findByGradeOrderBySortOrderAsc(1).stream()
                .filter(s -> s.getName().equals("자료의 정리와 해석") || "상대도수".equals(s.getName())).toList();
        Long keep = standardUnits.findByGradeOrderBySortOrderAsc(1).stream().filter(s -> s.getName().equals("다각형"))
                .findFirst().orElseThrow().getId();
        standardUnits.deleteAll(stats.stream().filter(s -> s.getName().equals("상대도수")).toList());
        standardUnits.flush();

        loader.run(null);

        assertThat(loader.smallUnitNames(1)).contains("상대도수");
        assertThat(standardUnits.findById(keep)).isPresent();
    }
}
