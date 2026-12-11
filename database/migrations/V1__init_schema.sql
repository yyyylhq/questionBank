-- MySQL 8.4 LTS. Apply once to an empty, explicitly selected schema.
SET NAMES utf8mb4;
SET SESSION time_zone = '+00:00';

CREATE TABLE `education_stage` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `code` VARCHAR(16) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_education_stage_1 (code),
    CONSTRAINT ck_education_stage_1 CHECK (code IN ('JUNIOR','SENIOR')),
    CONSTRAINT ck_education_stage_2 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `iam_user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `username` VARCHAR(64) NOT NULL,
    `password_hash` VARCHAR(255) NOT NULL,
    `display_name` VARCHAR(100) NOT NULL,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_iam_user_1 (username),
    CONSTRAINT ck_iam_user_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `iam_role` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `code` VARCHAR(32) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_iam_role_1 (code),
    CONSTRAINT ck_iam_role_1 CHECK (code IN ('ADMIN','UPLOADER','REVIEWER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_type` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `code` VARCHAR(32) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_type_1 (code),
    CONSTRAINT ck_question_type_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `school` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `name` VARCHAR(200) NOT NULL,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_school_1 (name),
    CONSTRAINT ck_school_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `subject` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `stage_id` BIGINT NOT NULL,
    `code` VARCHAR(1) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `next_child_no` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_subject_1 (code),
    UNIQUE KEY uq_subject_2 (stage_id, name),
    KEY ix_subject_1 (stage_id, is_active, sort_order),
    CONSTRAINT fk_subject_stage FOREIGN KEY (stage_id) REFERENCES `education_stage` (id),
    CONSTRAINT ck_subject_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `grade` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `stage_id` BIGINT NOT NULL,
    `code` VARCHAR(2) COLLATE utf8mb4_0900_bin NOT NULL,
    `level_order` TINYINT UNSIGNED NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_grade_1 (code),
    UNIQUE KEY uq_grade_2 (level_order),
    UNIQUE KEY uq_grade_3 (id, stage_id),
    KEY ix_grade_1 (stage_id, level_order),
    CONSTRAINT fk_grade_stage FOREIGN KEY (stage_id) REFERENCES `education_stage` (id),
    CONSTRAINT ck_grade_1 CHECK (level_order > 0),
    CONSTRAINT ck_grade_2 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `knowledge_section` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `subject_id` BIGINT NOT NULL,
    `code` VARCHAR(24) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `next_child_no` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_knowledge_section_1 (code),
    KEY ix_knowledge_section_1 (subject_id, is_active, sort_order),
    CONSTRAINT fk_knowledge_section_subject FOREIGN KEY (subject_id) REFERENCES `subject` (id),
    CONSTRAINT ck_knowledge_section_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `knowledge_point` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `knowledge_section_id` BIGINT NOT NULL,
    `code` VARCHAR(48) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `next_child_no` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_knowledge_point_1 (code),
    KEY ix_knowledge_point_1 (knowledge_section_id, is_active, sort_order),
    CONSTRAINT fk_knowledge_point_knowledge_section FOREIGN KEY (knowledge_section_id) REFERENCES `knowledge_section` (id),
    CONSTRAINT ck_knowledge_point_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_category` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `knowledge_point_id` BIGINT NOT NULL,
    `code` VARCHAR(72) COLLATE utf8mb4_0900_bin NOT NULL,
    `name` VARCHAR(100) NOT NULL,
    `sort_order` INT UNSIGNED NOT NULL DEFAULT 0,
    `is_active` TINYINT NOT NULL DEFAULT 1,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_category_1 (code),
    KEY ix_question_category_1 (knowledge_point_id, is_active, sort_order),
    CONSTRAINT fk_question_category_knowledge_point FOREIGN KEY (knowledge_point_id) REFERENCES `knowledge_point` (id),
    CONSTRAINT ck_question_category_1 CHECK (is_active IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `iam_user_role` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `role_id` BIGINT NOT NULL,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_iam_user_role_1 (user_id, role_id),
    KEY ix_iam_user_role_1 (role_id, user_id),
    CONSTRAINT fk_iam_user_role_user FOREIGN KEY (user_id) REFERENCES `iam_user` (id),
    CONSTRAINT fk_iam_user_role_role FOREIGN KEY (role_id) REFERENCES `iam_role` (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `created_by` BIGINT NOT NULL,
    `current_version_id` BIGINT NULL DEFAULT NULL,
    `latest_version_id` BIGINT NULL DEFAULT NULL,
    `is_deleted` TINYINT NOT NULL DEFAULT 0,
    `deleted_at` DATETIME(6) NULL DEFAULT NULL,
    `deleted_by` BIGINT NULL DEFAULT NULL,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_question_1 (created_by),
    KEY ix_question_2 (deleted_by),
    KEY ix_question_3 (is_deleted, current_version_id),
    KEY ix_question_4 (id, current_version_id),
    KEY ix_question_5 (id, latest_version_id),
    CONSTRAINT fk_question_created_by FOREIGN KEY (created_by) REFERENCES `iam_user` (id),
    CONSTRAINT fk_question_deleted_by FOREIGN KEY (deleted_by) REFERENCES `iam_user` (id),
    CONSTRAINT ck_question_1 CHECK ((is_deleted = 0 AND deleted_at IS NULL AND deleted_by IS NULL) OR (is_deleted = 1 AND deleted_at IS NOT NULL AND deleted_by IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_version` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `question_id` BIGINT NOT NULL,
    `version_no` INT UNSIGNED NOT NULL,
    `status` VARCHAR(12) COLLATE utf8mb4_0900_bin NOT NULL DEFAULT 'DRAFT',
    `pending_slot` TINYINT GENERATED ALWAYS AS (CASE WHEN status = 'PENDING' THEN 1 ELSE NULL END) VIRTUAL,
    `stage_id` BIGINT NOT NULL,
    `subject_id` BIGINT NOT NULL,
    `primary_category_id` BIGINT NOT NULL,
    `min_grade_id` BIGINT NOT NULL,
    `question_type_id` BIGINT NOT NULL,
    `school_id` BIGINT NULL DEFAULT NULL,
    `source_year` SMALLINT UNSIGNED NULL DEFAULT NULL,
    `difficulty` DECIMAL(4,3) NOT NULL,
    `content` JSON NOT NULL,
    `answer` JSON NULL DEFAULT NULL,
    `analysis` JSON NULL DEFAULT NULL,
    `content_text` MEDIUMTEXT NOT NULL,
    `content_version` SMALLINT UNSIGNED NOT NULL DEFAULT 1,
    `created_by` BIGINT NOT NULL,
    `submitted_at` DATETIME(6) NULL DEFAULT NULL,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_version_1 (question_id, id),
    UNIQUE KEY uq_question_version_2 (question_id, version_no),
    UNIQUE KEY uq_question_version_3 (question_id, pending_slot),
    KEY ix_question_version_1 (subject_id, stage_id, min_grade_id),
    KEY ix_question_version_2 (primary_category_id),
    KEY ix_question_version_3 (question_type_id),
    KEY ix_question_version_4 (school_id),
    KEY ix_question_version_5 (created_by),
    KEY ix_question_version_6 (status, submitted_at, id),
    KEY ix_question_version_7 (min_grade_id, stage_id),
    FULLTEXT KEY ft_question_version_content_text (content_text) WITH PARSER ngram,
    CONSTRAINT fk_question_version_question FOREIGN KEY (question_id) REFERENCES `question` (id),
    CONSTRAINT fk_question_version_subject FOREIGN KEY (subject_id) REFERENCES `subject` (id),
    CONSTRAINT fk_question_version_primary_category FOREIGN KEY (primary_category_id) REFERENCES `question_category` (id),
    CONSTRAINT fk_question_version_question_type FOREIGN KEY (question_type_id) REFERENCES `question_type` (id),
    CONSTRAINT fk_question_version_school FOREIGN KEY (school_id) REFERENCES `school` (id),
    CONSTRAINT fk_question_version_created_by FOREIGN KEY (created_by) REFERENCES `iam_user` (id),
    CONSTRAINT fk_question_version_grade_stage FOREIGN KEY (min_grade_id, stage_id) REFERENCES `grade` (id, stage_id),
    CONSTRAINT ck_question_version_1 CHECK (version_no > 0),
    CONSTRAINT ck_question_version_2 CHECK (content_version > 0),
    CONSTRAINT ck_question_version_3 CHECK (difficulty BETWEEN 0 AND 1),
    CONSTRAINT ck_question_version_4 CHECK (source_year IS NULL OR source_year BETWEEN 1000 AND 9999),
    CONSTRAINT ck_question_version_5 CHECK (status IN ('DRAFT','PENDING','APPROVED','REJECTED')),
    CONSTRAINT ck_question_version_6 CHECK ((status = 'DRAFT' AND submitted_at IS NULL) OR (status <> 'DRAFT' AND submitted_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_option` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `question_version_id` BIGINT NOT NULL,
    `position` SMALLINT UNSIGNED NOT NULL,
    `content` JSON NOT NULL,
    `is_correct` TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_option_1 (question_version_id, id),
    UNIQUE KEY uq_question_option_2 (question_version_id, position),
    CONSTRAINT fk_question_option_question_version FOREIGN KEY (question_version_id) REFERENCES `question_version` (id),
    CONSTRAINT ck_question_option_1 CHECK (position > 0),
    CONSTRAINT ck_question_option_2 CHECK (is_correct IN (0,1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_secondary_category` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `question_version_id` BIGINT NOT NULL,
    `category_id` BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_secondary_category_1 (question_version_id, category_id),
    KEY ix_question_secondary_category_1 (category_id, question_version_id),
    CONSTRAINT fk_question_secondary_category_question_version FOREIGN KEY (question_version_id) REFERENCES `question_version` (id),
    CONSTRAINT fk_question_secondary_category_category FOREIGN KEY (category_id) REFERENCES `question_category` (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_review` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `question_version_id` BIGINT NOT NULL,
    `reviewed_by` BIGINT NOT NULL,
    `decision` VARCHAR(12) COLLATE utf8mb4_0900_bin NOT NULL,
    `comment` TEXT NULL DEFAULT NULL,
    `reviewed_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_review_1 (question_version_id),
    KEY ix_question_review_1 (reviewed_by, reviewed_at),
    CONSTRAINT fk_question_review_question_version FOREIGN KEY (question_version_id) REFERENCES `question_version` (id),
    CONSTRAINT fk_question_review_reviewed_by FOREIGN KEY (reviewed_by) REFERENCES `iam_user` (id),
    CONSTRAINT ck_question_review_1 CHECK (decision IN ('APPROVED','REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `file_resource` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `storage_key` VARCHAR(512) COLLATE utf8mb4_0900_bin NOT NULL,
    `original_name` VARCHAR(255) NOT NULL,
    `media_type` VARCHAR(100) NOT NULL,
    `size_bytes` BIGINT UNSIGNED NOT NULL,
    `storage_status` VARCHAR(16) COLLATE utf8mb4_0900_bin NOT NULL DEFAULT 'AVAILABLE',
    `uploaded_by` BIGINT NOT NULL,
    `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_file_resource_1 (storage_key),
    KEY ix_file_resource_1 (uploaded_by),
    KEY ix_file_resource_2 (storage_status, updated_at),
    CONSTRAINT fk_file_resource_uploaded_by FOREIGN KEY (uploaded_by) REFERENCES `iam_user` (id),
    CONSTRAINT ck_file_resource_1 CHECK (size_bytes > 0),
    CONSTRAINT ck_file_resource_2 CHECK (storage_status IN ('AVAILABLE','DELETE_PENDING'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

CREATE TABLE `question_version_resource` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `question_version_id` BIGINT NOT NULL,
    `file_resource_id` BIGINT NOT NULL,
    `document_type` VARCHAR(8) COLLATE utf8mb4_0900_bin NOT NULL,
    `option_id` BIGINT NULL DEFAULT NULL,
    `option_scope` BIGINT GENERATED ALWAYS AS (COALESCE(option_id, 0)) VIRTUAL NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_question_version_resource_1 (question_version_id, document_type, option_scope, file_resource_id),
    KEY ix_question_version_resource_1 (file_resource_id),
    KEY ix_question_version_resource_2 (question_version_id, option_id),
    CONSTRAINT fk_question_version_resource_question_version FOREIGN KEY (question_version_id) REFERENCES `question_version` (id),
    CONSTRAINT fk_question_version_resource_file_resource FOREIGN KEY (file_resource_id) REFERENCES `file_resource` (id),
    CONSTRAINT fk_question_version_resource_version_option FOREIGN KEY (question_version_id, option_id) REFERENCES `question_option` (question_version_id, id),
    CONSTRAINT ck_question_version_resource_1 CHECK ((document_type = 'OPTION' AND option_id IS NOT NULL AND option_id > 0) OR (document_type IN ('CONTENT','ANSWER','ANALYSIS') AND option_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci ROW_FORMAT=DYNAMIC;

-- Install the two version pointers after all tables exist.
ALTER TABLE `question`
    ADD CONSTRAINT fk_question_current_version FOREIGN KEY (id, current_version_id) REFERENCES `question_version` (question_id, id),
    ADD CONSTRAINT fk_question_latest_version FOREIGN KEY (id, latest_version_id) REFERENCES `question_version` (question_id, id);

START TRANSACTION;

INSERT INTO education_stage (code, name) VALUES
    ('JUNIOR', '初中'),
    ('SENIOR', '高中');

INSERT INTO grade (stage_id, code, name, level_order)
SELECT stage.id, seed.code, seed.name, seed.level_order
FROM (
    SELECT 'JUNIOR' AS stage_code, 'J1' AS code, '七年级' AS name, 1 AS level_order
    UNION ALL SELECT 'JUNIOR', 'J2', '八年级', 2
    UNION ALL SELECT 'JUNIOR', 'J3', '九年级', 3
    UNION ALL SELECT 'SENIOR', 'S1', '高一', 4
    UNION ALL SELECT 'SENIOR', 'S2', '高二', 5
    UNION ALL SELECT 'SENIOR', 'S3', '高三', 6
) AS seed
JOIN education_stage AS stage ON CONVERT(seed.stage_code USING utf8mb4) COLLATE utf8mb4_0900_bin = stage.code
ORDER BY seed.level_order;

INSERT INTO iam_role (code, name) VALUES
    ('ADMIN', '管理员'),
    ('UPLOADER', '题目上传人员'),
    ('REVIEWER', '题目审核人员');

INSERT INTO question_type (code, name, sort_order) VALUES
    ('SINGLE_CHOICE', '单选题', 0),
    ('MULTIPLE_CHOICE', '多选题', 1),
    ('FILL_BLANK', '填空题', 2),
    ('TRUE_FALSE', '判断题', 3),
    ('SHORT_ANSWER', '简答题', 4),
    ('CALCULATION', '计算题', 5),
    ('PROOF', '证明题', 6),
    ('COMPREHENSIVE', '综合题', 7),
    ('EXPERIMENT', '实验题', 8),
    ('ESSAY', '作文题', 9);

COMMIT;
