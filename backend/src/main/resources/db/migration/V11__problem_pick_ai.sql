-- 뽑힌 문제 AI 작업(설계서 5장 B, 5.5-5, 11-07 사용자 승인)
-- explanation_source: 정답지에서 짝지은 풀이 원문(읽기 전용). 뽑힐 때 해설 요약의 입력, AI가 실패하면 앞부분을 해설로 쓴다
-- body_checked_at: AI 본문 대조를 끝낸 때(다시 뽑혀도 부르지 않는다)
ALTER TABLE problem ADD COLUMN explanation_source CLOB;
ALTER TABLE problem ADD COLUMN body_checked_at TIMESTAMP;
