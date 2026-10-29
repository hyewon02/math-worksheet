-- v2 로드맵 3단계(설계서 6장): 사진·검수 방식 전용 표와 칸을 지운다.
-- - 사진 등록·OCR·나누기(upload_batch, source_image, ocr_job, ocr_result, split_draft)와 태그(tag, problem_tag),
--   공통 지문의 사진 영역(problem_group_region)은 쓰지 않는다. 사진 방식 코드는 태그 v1-photo에 보관.
-- - 문제의 검수 상태·보류 메모·휴지통 시각 대신 품질 상태(정상 / 확인 필요 / 제외)와 확인 필요 사유를 둔다.
--   기존 문제(개발용 샘플)는 검수 완료면 정상, 휴지통이면 제외, 그 밖은 확인 필요로 옮긴다.
-- - 문제 영역은 사진 대신 책 파일 + 파일 안 쪽을 가리킨다(책 표는 V6).

-- ---------- 문제 품질 상태 ----------

ALTER TABLE problem ADD COLUMN quality_status VARCHAR(10) NOT NULL DEFAULT 'NORMAL';
ALTER TABLE problem ADD COLUMN quality_reasons CLOB;

UPDATE problem SET quality_status = 'EXCLUDED' WHERE deleted_at IS NOT NULL;
UPDATE problem SET quality_status = 'CHECK', quality_reasons = '검수를 마치지 않은 문제(사진 방식)'
    WHERE deleted_at IS NULL AND review_status <> 'DONE';

ALTER TABLE problem ADD CONSTRAINT ck_problem_quality CHECK (quality_status IN ('NORMAL', 'CHECK', 'EXCLUDED'));

DROP INDEX idx_problem_bank;
ALTER TABLE problem DROP CONSTRAINT ck_problem_review_status;
ALTER TABLE problem DROP COLUMN review_status;
ALTER TABLE problem DROP COLUMN hold_memo;
ALTER TABLE problem DROP COLUMN deleted_at;
CREATE INDEX idx_problem_bank ON problem (quality_status, created_at);

-- ---------- 사진 방식 표 ----------

DROP TABLE problem_tag;
DROP TABLE tag;
DROP TABLE problem_group_region;
DROP TABLE split_draft;
DROP TABLE ocr_result;
DROP TABLE ocr_job;

-- 문제 영역: 사진 → 책 파일 + 쪽. 사진을 가리키던 외래 키는 사진 표와 함께 지운다(CASCADE)
DROP INDEX idx_problem_region_image;
DROP TABLE source_image CASCADE;
DROP TABLE upload_batch;
ALTER TABLE problem_region DROP COLUMN source_image_id;
ALTER TABLE problem_region ADD COLUMN book_file_id BIGINT;
ALTER TABLE problem_region ADD COLUMN file_page INT;
ALTER TABLE problem_region ADD COLUMN printed_page INT;
