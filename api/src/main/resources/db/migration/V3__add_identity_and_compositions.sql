-- 恒等射は印で表す。始点と終点が同じ射を恒等射とみなさない。
ALTER TABLE morphisms ADD COLUMN is_identity BOOLEAN NOT NULL DEFAULT FALSE;

-- 合成の表。同じ (first, then) の行が2つあっても保存できるよう、主キーは position にする。重複は検証が示す。
-- 外部キーは projects への1本だけにする(V2 と同じ)。first、then、result の参照は取り込みでは確かめない。
CREATE TABLE compositions (
    project_id  CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    category_id VARCHAR(200) NOT NULL,
    first_id    VARCHAR(200) NOT NULL,
    then_id     VARCHAR(200) NOT NULL,
    result_id   VARCHAR(200) NOT NULL,
    position    INT          NOT NULL,
    PRIMARY KEY (project_id, category_id, position),
    CONSTRAINT fk_compositions_project FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_bin;
