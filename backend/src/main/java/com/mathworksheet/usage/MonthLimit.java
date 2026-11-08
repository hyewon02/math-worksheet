package com.mathworksheet.usage;

import org.springframework.stereotype.Component;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.settings.AppSettings;

/**
 * 월 사용 한도(6-3, 11-08 사용자 결정 "멈추고 알림"): 이번 달 어림 요금이 한도에 닿으면 돈이 드는 새 작업
 * (책 글자 읽기, AI 분류·확인·변형)을 시작하지 않는다. 시험지 만들기(Word)는 막지 않는다. 계속하려면 설정에서 한도를 올리거나 비운다.
 */
@Component
public class MonthLimit {

    /** 화면 표시와 같은 어림 환율 */
    public static final int WON_PER_DOLLAR = 1500;

    private final CostLog costs;
    private final AppSettings settings;

    public MonthLimit(CostLog costs, AppSettings settings) {
        this.costs = costs;
        this.settings = settings;
    }

    /** 한도에 닿았으면 안내 글, 아니면 null */
    public String reached() {
        Integer limit = settings.get().monthLimitWon();
        if (limit == null) {
            return null;
        }
        long spent = Math.round(costs.summary().month().dollars() * WON_PER_DOLLAR);
        if (spent < limit) {
            return null;
        }
        return String.format("이번 달 사용 요금(약 %,d원)이 설정한 한도(%,d원)에 닿아 멈췄습니다. 계속하려면 설정에서 한도를 올리거나 비워 주세요.",
                spent, limit);
    }

    /** 한도에 닿았으면 작업을 막는다 */
    public void check() {
        String why = reached();
        if (why != null) {
            throw ApiException.badRequest(why);
        }
    }
}
