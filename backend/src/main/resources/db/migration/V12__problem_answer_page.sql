-- 고치기 창에서 정답지 그 쪽을 바로 보여 주기 위한 위치(11-07 비교 2차 사용자 의견 5번)
-- 짝지은 정답지 답(풀이가 있으면 풀이)의 정답 파일과 파일 안 쪽. 이전에 등록한 책은 비어 있다
ALTER TABLE problem ADD COLUMN answer_file_id BIGINT;
ALTER TABLE problem ADD COLUMN answer_file_page INT;
