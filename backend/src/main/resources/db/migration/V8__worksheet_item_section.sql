-- v2 5단계 유형 연습지(설계서 8장): 문항 앞 회차 제목("유사문제 1회", 나오면 번호를 1부터 다시)과
-- 문제 위 유형 이름. 문제 내용(스냅샷)이 아니라 문제지 배치 정보라 문항에 둔다. 기존 문항은 NULL(예전과 같은 문제지).
ALTER TABLE worksheet_item ADD COLUMN section_title VARCHAR(100);
ALTER TABLE worksheet_item ADD COLUMN type_label VARCHAR(200);
