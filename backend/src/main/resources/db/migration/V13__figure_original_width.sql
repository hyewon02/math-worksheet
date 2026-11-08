-- 그림 크기 단추(11-08 사용자 의견): 선생님이 30~100%를 골라도 원래 인쇄 크기로 되돌릴 수 있게 처음 크기를 따로 남긴다
ALTER TABLE figure ADD COLUMN original_width_cm DOUBLE;
UPDATE figure SET original_width_cm = width_cm WHERE width_cm IS NOT NULL;
