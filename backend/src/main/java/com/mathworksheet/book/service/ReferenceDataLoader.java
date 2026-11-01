package com.mathworksheet.book.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.mathworksheet.ai.task.StandardUnits;
import com.mathworksheet.book.domain.Publisher;
import com.mathworksheet.book.domain.StandardUnit;
import com.mathworksheet.book.domain.UnitLevel;
import com.mathworksheet.book.repository.PublisherRepository;
import com.mathworksheet.book.repository.StandardUnitRepository;

/**
 * 앱이 켜질 때 비어 있으면 넣는 기준 자료(설계서 14장).
 * <ul>
 *   <li>표준 단원: 개발자가 미리 넣는 목록(리소스 ai/standard-units.json). 중단원 아래 소단원까지</li>
 *   <li>기본 출판사 설정: 출판사를 몰라도 돌아가는 기본 규칙. 처음 보는 출판사의 책은 이 설정으로 시작한다</li>
 * </ul>
 * 이미 들어 있으면 건드리지 않는다(선생님이 확인한 출판사 설정을 덮어쓰지 않음).
 */
@Component
public class ReferenceDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ReferenceDataLoader.class);

    public static final String DEFAULT_PUBLISHER = "기본 설정";
    /** 출판사 설정 JSON의 첫 모양: 구역 이름 → 뽑기 여부(선생님 확인 결과). 비어 있으면 기본 규칙(SectionRules) */
    public static final String DEFAULT_SETTINGS = "{\"sectionChoices\":{}}";

    private final StandardUnitRepository standardUnits;
    private final PublisherRepository publishers;

    public ReferenceDataLoader(StandardUnitRepository standardUnits, PublisherRepository publishers) {
        this.standardUnits = standardUnits;
        this.publishers = publishers;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // 목록에 새로 생긴 단원만 더하고 순서는 목록대로 맞춘다. 이미 있는 단원(문제·유형이 연결됨)은 지우지 않는다
        List<StandardUnit> existing = standardUnits.findAll();
        int order = 0;
        int added = 0;
        for (StandardUnits.Unit u : StandardUnits.load()) {
            StandardUnit mid = find(existing, null, UnitLevel.MID, u.grade(), u.name());
            if (mid == null) {
                mid = standardUnits.save(new StandardUnit(null, UnitLevel.MID, u.grade(), u.semester(), ++order, u.name()));
                existing.add(mid);
                added++;
            } else {
                mid.moveTo(++order);
            }
            for (String sub : u.subs()) {
                StandardUnit small = find(existing, mid.getId(), UnitLevel.SMALL, u.grade(), sub);
                if (small == null) {
                    existing.add(standardUnits.save(new StandardUnit(mid.getId(), UnitLevel.SMALL, u.grade(), u.semester(), ++order, sub)));
                    added++;
                } else {
                    small.moveTo(++order);
                }
            }
        }
        if (added > 0) {
            log.info("표준 단원 {}개를 넣었습니다", added);
        }
        if (publishers.findByName(DEFAULT_PUBLISHER).isEmpty()) {
            publishers.save(new Publisher(DEFAULT_PUBLISHER, DEFAULT_SETTINGS, true, null));
        }
    }

    private static StandardUnit find(List<StandardUnit> list, Long parentId, UnitLevel level, int grade, String name) {
        return list.stream().filter(s -> s.getLevel() == level && s.getGrade() == grade && s.getName().equals(name)
                && java.util.Objects.equals(s.getParentId(), parentId)).findFirst().orElse(null);
    }

    /** 테스트·개발용: 학년의 소단원 이름 */
    public List<String> smallUnitNames(int grade) {
        return standardUnits.findByGradeOrderBySortOrderAsc(grade).stream().filter(s -> s.getLevel() == UnitLevel.SMALL)
                .map(StandardUnit::getName).toList();
    }
}
