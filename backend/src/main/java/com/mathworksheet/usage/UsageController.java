package com.mathworksheet.usage;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 사용 요금 화면(11-08). 화면이 몇 초마다 다시 불러 실시간에 가깝게 보여 준다 */
@RestController
@RequestMapping("/api/usage")
public class UsageController {

    private final CostLog costs;

    public UsageController(CostLog costs) {
        this.costs = costs;
    }

    @GetMapping("/costs")
    public CostLog.Summary costs() {
        return costs.summary();
    }
}
