-- Preserve existing codes and references while allowing additional stages.
ALTER TABLE education_stage
    DROP CHECK ck_education_stage_1,
    ADD CONSTRAINT ck_stage_code_nonempty CHECK (CHAR_LENGTH(TRIM(code)) > 0),
    ADD UNIQUE KEY uq_stage_name (name);
ALTER TABLE question_category MODIFY COLUMN code VARCHAR(88) COLLATE utf8mb4_0900_bin NOT NULL;
ALTER TABLE knowledge_point MODIFY COLUMN code VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL;
ALTER TABLE knowledge_section MODIFY COLUMN code VARCHAR(40) COLLATE utf8mb4_0900_bin NOT NULL;
ALTER TABLE subject MODIFY COLUMN code VARCHAR(16) COLLATE utf8mb4_0900_bin NOT NULL;
