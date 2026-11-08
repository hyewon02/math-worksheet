package com.mathworksheet.ai;

import com.mathworksheet.usage.CostLog;

/**
 * 실제 AI 호출마다 사용 요금을 기록한다(11-08, 사용 요금 화면). 저장본으로 대신한 호출은 0원이라 남기지 않는다.
 * 요청·응답 글자는 기록하지 않는다(용도·모델·토큰 수·어림 금액만).
 */
public class RecordingLlmClient implements LlmClient {

    private final LlmClient inner;
    private final CostLog costs;

    public RecordingLlmClient(LlmClient inner, CostLog costs) {
        this.inner = inner;
        this.costs = costs;
    }

    @Override
    public Response call(Request request) {
        Response res = inner.call(request);
        if (!res.cached()) {
            costs.ai(request.purpose().label, res.model(), res.inputTokens(), res.outputTokens(), res.cost());
        }
        return res;
    }

    @Override
    public boolean needsKey() {
        return inner.needsKey();
    }
}
