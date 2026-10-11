-- 그림 손질(로드맵 5단계, 설계서 9장): 처음 잘라내거나 올린 그림은 그대로 두고, 손질한 그림을 따로 저장한다.
-- 손질 내용(흑백 정리·회전·지우개 자국)을 기록해 두어 다시 손질하거나 처음으로 되돌릴 수 있다.
-- 손질할 때마다 새 파일을 만들고 file_path만 바꾼다. 저장된 문제지 스냅샷이 가리키는 옛 파일은 덮어쓰지 않는다.

-- 처음 잘라내거나 올린 그림 파일(손질 전). 비어 있으면 file_path가 처음 그림이다
ALTER TABLE figure ADD COLUMN original_path VARCHAR(500);
-- 손질 내용 JSON. 비어 있으면 손질하지 않은 그림
ALTER TABLE figure ADD COLUMN edit_recipe CLOB;
