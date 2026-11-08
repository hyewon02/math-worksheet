-- 정답이 그림인 문제(작도·표시하기, 11-08 사용자 결정): 답지에 그림은 넣지 않고 "그림으로 답하는 문제: 정답지 해설 참고"로 적는다
ALTER TABLE problem ADD COLUMN figure_answer BOOLEAN NOT NULL DEFAULT FALSE;
