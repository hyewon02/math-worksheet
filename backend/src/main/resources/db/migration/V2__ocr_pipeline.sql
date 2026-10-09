-- 로드맵 3단계(검수 화면) 백엔드: 사진 등록, OCR 작업 대기열, 문제 나누기.
-- V1의 테이블에 칸만 더한다. 이미 적용된 V1은 고치지 않는다.

-- ---------- 사진 ----------

-- 사진 파일 원래 이름(화면 표시·정렬), 묶음 안 순서(파일명 순)
ALTER TABLE source_image ADD COLUMN original_name VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE source_image ADD COLUMN sort_order INT NOT NULL DEFAULT 0;
-- Mathpix 좌표의 기준 크기(응답의 image_width/height). OCR 전에는 비어 있다
ALTER TABLE source_image ADD COLUMN width INT;
ALTER TABLE source_image ADD COLUMN height INT;
-- 문제 나누기를 확정했는지. 확정된 사진의 문제는 검수 대기가 된다
ALTER TABLE source_image ADD COLUMN split_confirmed BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_source_image_batch ON source_image (upload_batch_id, sort_order);

-- 월 한도 확인 창에서 취소하면 등록만 남는다(설계서 5장 흐름도 "등록만 유지")
ALTER TABLE upload_batch ADD COLUMN ocr_requested BOOLEAN NOT NULL DEFAULT FALSE;

-- ---------- OCR 작업 ----------

-- 사진 1장 = 작업 1건. 사람이 다시 시도해도 같은 작업을 쓴다
ALTER TABLE ocr_job ADD CONSTRAINT uk_ocr_job_image UNIQUE (source_image_id);
ALTER TABLE ocr_job ADD CONSTRAINT ck_ocr_job_status CHECK (status IN ('WAITING', 'RUNNING', 'DONE', 'FAILED'));
-- 일시 오류 뒤 다시 시도할 시각(간격을 늘려 가며)
ALTER TABLE ocr_job ADD COLUMN next_attempt_at TIMESTAMP;
-- 인증·결제 오류: 재시도하지 않고 "API 키를 확인하세요" 안내(설계서 10장)
ALTER TABLE ocr_job ADD COLUMN key_problem BOOLEAN NOT NULL DEFAULT FALSE;

-- 사진 1장의 원문은 하나뿐이다. 같은 사진을 다시 OCR하지 않는다
ALTER TABLE ocr_result ADD CONSTRAINT uk_ocr_result_image UNIQUE (source_image_id);

CREATE INDEX idx_problem_region_image ON problem_region (source_image_id);

-- ---------- 문제 나누기 ----------

-- 확정 전 나누기 결과(업로드 묶음 하나에 하나). 문제 하나가 사진 여러 장의 영역을 가질 수 있고(합치기),
-- 공통 지문 묶음도 영역으로 정하므로 묶음 단위 JSON으로 둔다. 확정하면 문제(검수 대기)로 옮기고 지운다.
CREATE TABLE split_draft (
    upload_batch_id BIGINT    PRIMARY KEY REFERENCES upload_batch (id),
    draft           CLOB      NOT NULL,
    version         BIGINT    NOT NULL DEFAULT 0,
    updated_at      TIMESTAMP NOT NULL
);
