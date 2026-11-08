-- 선생님이 문제를 고치거나 확인한 때(고치기·정답·이상 없음·제외·다시 쓰기·나누기·그림). 책 다시 분석(6-2)이 선생님 작업을 지우지 않게 막는 데 쓴다.
-- 이 칸이 생기기 전의 작업은 알 수 없다(비어 있음)
ALTER TABLE problem ADD COLUMN teacher_touched_at TIMESTAMP;
