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
}
