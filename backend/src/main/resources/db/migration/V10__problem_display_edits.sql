-- 설계서 8장 표시 보정(11-05): 저장 본문은 그대로 두고, Word·화면에 보일 때 적용할 자리(□ 넣기, 낱말 중간 공백 빼기)를 JSON으로 둔다.
-- 본문을 고치면 비운다. 기존 문제는 NULL이라 예전과 같다.
ALTER TABLE problem ADD COLUMN display_edits CLOB;
