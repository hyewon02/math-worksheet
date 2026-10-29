-- 구역 표는 변환 뒤에 확인한다(설계서 14장, 10-29 결정): "먼저 변환 중" 상태를 없애고 "구역 확인 대기"를 둔다.
-- 지금까지 만든 등록 작업이 없으므로(V6 직후) 옮길 데이터는 없다.
ALTER TABLE book_import DROP CONSTRAINT ck_book_import_state;
ALTER TABLE book_import ADD CONSTRAINT ck_book_import_state
    CHECK (state IN ('UNIT_CHECK', 'CONVERT', 'SECTION_CHECK', 'ANALYZE', 'TYPE_CHECK', 'DONE', 'FAILED'));
