-- 설계서 9장(11-03): 원본 그림은 인쇄 크기(cm) 그대로 쓴다. 비어 있으면 예전처럼 단 너비 대비 %(display_width)를 쓴다.
-- 선생님이 크기를 직접 고르면 비운다. 기존 그림은 NULL이라 저장된 문제지 모양이 바뀌지 않는다.
ALTER TABLE figure ADD COLUMN width_cm DOUBLE PRECISION;
