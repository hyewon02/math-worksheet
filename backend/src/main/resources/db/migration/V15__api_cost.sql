-- 돈이 드는 외부 호출 기록(11-08 사용자 요청: AI 비용을 실시간으로 보는 화면). 저장본(같은 요청)으로 대신한 호출은 0원이라 남기지 않는다.
-- 금액은 앱이 단가표로 계산한 어림값이고, 정확한 금액은 각 회사 청구서가 기준이다
CREATE TABLE api_cost (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    called_at     TIMESTAMP     NOT NULL,
    service       VARCHAR(20)   NOT NULL,
    purpose       VARCHAR(60)   NOT NULL,
    model         VARCHAR(80),
    input_tokens  INT           NOT NULL DEFAULT 0,
    output_tokens INT           NOT NULL DEFAULT 0,
    pages         INT           NOT NULL DEFAULT 0,
    dollars       DOUBLE        NOT NULL,
    CONSTRAINT ck_api_cost_service CHECK (service IN ('AI', 'MATHPIX'))
);
CREATE INDEX ix_api_cost_at ON api_cost (called_at);
