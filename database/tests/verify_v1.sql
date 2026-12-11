-- Run once after V1, on a new disposable schema named qb_v1_test_*.
-- Fixtures are committed to make them visible to InnoDB full-text search.
SET NAMES utf8mb4;
SET SESSION time_zone = '+00:00';

DELIMITER $$
CREATE PROCEDURE verify_v1()
BEGIN
    IF VERSION() NOT LIKE '8.4.%' OR LEFT(DATABASE(), 11) <> 'qb_v1_test_'
        OR @@SESSION.foreign_key_checks <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected MySQL 8.4 and qb_v1_test_* with constraints enabled';
    END IF;

    IF (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
            AND engine = 'InnoDB' AND table_collation = 'utf8mb4_0900_ai_ci'
            AND row_format = 'Dynamic') <> 18
        OR (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE()) <> 137
        OR (SELECT COUNT(*) FROM information_schema.table_constraints
            WHERE constraint_schema = DATABASE() AND constraint_type = 'FOREIGN KEY') <> 27
        OR (SELECT COUNT(*) FROM information_schema.table_constraints
            WHERE constraint_schema = DATABASE() AND constraint_type = 'CHECK' AND enforced = 'YES') <> 25
        OR (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND seq_in_index = 1 AND index_name = 'PRIMARY') <> 18
        OR (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND seq_in_index = 1 AND index_name <> 'PRIMARY' AND non_unique = 0) <> 22
        OR (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND seq_in_index = 1 AND index_type = 'BTREE' AND non_unique = 1) <> 25
        OR (SELECT COUNT(*) FROM information_schema.statistics
            WHERE table_schema = DATABASE() AND table_name = 'question_version'
                AND column_name = 'content_text' AND index_type = 'FULLTEXT') <> 1
        OR (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE()
            AND extra = 'VIRTUAL GENERATED' AND (
                (table_name = 'question_version' AND column_name = 'pending_slot' AND is_nullable = 'YES')
                OR (table_name = 'question_version_resource' AND column_name = 'option_scope' AND is_nullable = 'NO')
            )) <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected V1 metadata';
    END IF;

    IF (SELECT COUNT(*) FROM education_stage WHERE code IN ('JUNIOR', 'SENIOR')) <> 2
        OR (SELECT COUNT(*) FROM grade JOIN education_stage ON education_stage.id = grade.stage_id
            WHERE (grade.code, grade.level_order, education_stage.code) IN (
                ('J1', 1, 'JUNIOR'), ('J2', 2, 'JUNIOR'), ('J3', 3, 'JUNIOR'),
                ('S1', 4, 'SENIOR'), ('S2', 5, 'SENIOR'), ('S3', 6, 'SENIOR')
            )) <> 6
        OR (SELECT COUNT(*) FROM iam_role WHERE code IN ('ADMIN', 'UPLOADER', 'REVIEWER')) <> 3
        OR (SELECT COUNT(*) FROM question_type WHERE code IN (
            'SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'FILL_BLANK', 'TRUE_FALSE',
            'SHORT_ANSWER', 'CALCULATION', 'PROOF', 'COMPREHENSIVE', 'EXPERIMENT', 'ESSAY'
        )) <> 10
        OR EXISTS (SELECT 1 FROM subject) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected V1 seed data';
    END IF;

    START TRANSACTION;
    INSERT INTO iam_user (username, password_hash, display_name)
    VALUES ('v1_fixture', 'fixture', '迁移验证');
    SET @fixture_user = LAST_INSERT_ID();
    SET @senior = (SELECT id FROM education_stage WHERE code = 'SENIOR');
    SET @senior_grade = (SELECT id FROM grade WHERE code = 'S1');
    SET @junior_grade = (SELECT id FROM grade WHERE code = 'J1');
    SET @choice = (SELECT id FROM question_type WHERE code = 'SINGLE_CHOICE');

    INSERT INTO subject (stage_id, code, name, next_child_no) VALUES (@senior, 'A', '语文', 1);
    SET @subject = LAST_INSERT_ID();
    INSERT INTO knowledge_section (subject_id, code, name, next_child_no) VALUES (@subject, 'A-0', '阅读', 1);
    SET @section = LAST_INSERT_ID();
    INSERT INTO knowledge_point (knowledge_section_id, code, name, next_child_no)
    VALUES (@section, 'A-0-0', '理解', 2);
    SET @point = LAST_INSERT_ID();
    INSERT INTO question_category (knowledge_point_id, code, name) VALUES (@point, 'A-0-0-0', '主旨');
    SET @category = LAST_INSERT_ID();
    INSERT INTO question_category (knowledge_point_id, code, name) VALUES (@point, 'A-0-0-1', '细节');
    SET @secondary_category = LAST_INSERT_ID();

    SET @phrase = '星河远航朗读理解练习题';
    SET @content = JSON_OBJECT('type', 'doc', 'content', JSON_ARRAY(JSON_OBJECT(
        'type', 'paragraph', 'content', JSON_ARRAY(JSON_OBJECT('type', 'text', 'text', @phrase))
    )));

    INSERT INTO question (created_by) VALUES (@fixture_user);
    SET @q1 = LAST_INSERT_ID();
    INSERT INTO question_version
        (question_id, version_no, stage_id, subject_id, primary_category_id, min_grade_id,
         question_type_id, difficulty, content, content_text, created_by)
    VALUES (@q1, 1, @senior, @subject, @category, @senior_grade, @choice, 0.500, @content, @phrase, @fixture_user);
    SET @v1 = LAST_INSERT_ID();
    UPDATE question SET latest_version_id = @v1 WHERE id = @q1;
    UPDATE question_version SET status = 'PENDING', submitted_at = CURRENT_TIMESTAMP(6) WHERE id = @v1;

    INSERT INTO question_version
        (question_id, version_no, stage_id, subject_id, primary_category_id, min_grade_id,
         question_type_id, difficulty, content, content_text, created_by)
    VALUES (@q1, 2, @senior, @subject, @category, @senior_grade, @choice, 0.500, @content, @phrase, @fixture_user);
    SET @v2 = LAST_INSERT_ID();
    UPDATE question SET latest_version_id = @v2 WHERE id = @q1;

    INSERT INTO question_version
        (question_id, version_no, stage_id, subject_id, primary_category_id, min_grade_id,
         question_type_id, difficulty, content, content_text, created_by)
    VALUES (@q1, 3, @senior, @subject, @category, @senior_grade, @choice, 0.500, @content, @phrase, @fixture_user);
    SET @v3 = LAST_INSERT_ID();
    UPDATE question SET latest_version_id = @v3 WHERE id = @q1;

    INSERT INTO question (created_by) VALUES (@fixture_user);
    SET @q2 = LAST_INSERT_ID();

    INSERT INTO question_option (question_version_id, `position`, content, is_correct) VALUES (@v1, 1, @content, 1);
    SET @option = LAST_INSERT_ID();
    INSERT INTO file_resource (storage_key, original_name, media_type, size_bytes, uploaded_by)
    VALUES ('v1-fixture.png', 'fixture.png', 'image/png', 100, @fixture_user);
    SET @resource = LAST_INSERT_ID();
    INSERT INTO question_version_resource (question_version_id, file_resource_id, document_type, option_id)
    VALUES (@v1, @resource, 'OPTION', @option), (@v1, @resource, 'CONTENT', NULL);
    INSERT INTO question_secondary_category (question_version_id, category_id) VALUES (@v1, @secondary_category);

    IF (SELECT pending_slot FROM question_version WHERE id = @v1) <> 1
        OR (SELECT COUNT(*) FROM question_version WHERE question_id = @q1 AND status = 'DRAFT'
            AND pending_slot IS NULL) <> 2
        OR (SELECT COUNT(*) FROM question_version_resource WHERE question_version_id = @v1
            AND ((document_type = 'OPTION' AND option_scope = @option)
                OR (document_type = 'CONTENT' AND option_scope = 0))) <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected generated column values';
    END IF;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 3819 SET rejected = TRUE;
        UPDATE question_version SET difficulty = 1.001 WHERE id = @v2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'difficulty CHECK accepted 1.001';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1062 SET rejected = TRUE;
        UPDATE question_version SET status = 'PENDING', submitted_at = CURRENT_TIMESTAMP(6) WHERE id = @v3;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'second PENDING accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1452 SET rejected = TRUE;
        UPDATE question SET current_version_id = @v1 WHERE id = @q2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'foreign current pointer accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1452 SET rejected = TRUE;
        UPDATE question SET latest_version_id = @v1 WHERE id = @q2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'foreign latest pointer accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1452 SET rejected = TRUE;
        UPDATE question_version SET min_grade_id = @junior_grade WHERE id = @v2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'grade from a different stage accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1452 SET rejected = TRUE;
        INSERT INTO question_version_resource (question_version_id, file_resource_id, document_type, option_id)
            VALUES (@v2, @resource, 'OPTION', @option);
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'option from a different version accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 3819 SET rejected = TRUE;
        INSERT INTO question_version_resource (question_version_id, file_resource_id, document_type, option_id)
            VALUES (@v1, @resource, 'ANALYSIS', @option);
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'non-OPTION row with option_id accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 3819 SET rejected = TRUE;
        INSERT INTO question_version_resource (question_version_id, file_resource_id, document_type)
            VALUES (@v1, @resource, 'OPTION');
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'OPTION row without option_id accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1062 SET rejected = TRUE;
        INSERT INTO question_version_resource (question_version_id, file_resource_id, document_type)
            VALUES (@v1, @resource, 'CONTENT');
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'duplicate CONTENT resource accepted';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1062 SET rejected = TRUE;
        INSERT INTO question_secondary_category (question_version_id, category_id) VALUES (@v1, @secondary_category);
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'duplicate secondary category accepted';
        END IF;
    END;

    -- Complete the second question before committing the fixtures.
    INSERT INTO question_version
        (question_id, version_no, stage_id, subject_id, primary_category_id, min_grade_id,
         question_type_id, difficulty, content, content_text, created_by)
    VALUES (
        @q2, 1, @senior, @subject, @category, @senior_grade, @choice, 0.500,
        '{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"青山绿水"}]}]}',
        '青山绿水', @fixture_user
    );
    UPDATE question SET latest_version_id = LAST_INSERT_ID() WHERE id = @q2;
    COMMIT;

    IF NOT EXISTS (
        SELECT 1 FROM question_version WHERE id = @v1
            AND MATCH(content_text) AGAINST ('"星河远航朗读理解练习题"' IN BOOLEAN MODE)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected Chinese full-text match';
    END IF;

    SELECT VERSION() AS mysql_version, @@ngram_token_size AS ngram_token_size;
    SELECT id, MATCH(content_text) AGAINST ('星' IN BOOLEAN MODE) AS single_character_score
    FROM question_version WHERE id = @v1;
    SELECT 'PASS: V1 metadata, seed data, constraints and basic Chinese full-text search' AS result;
END$$
DELIMITER ;

CALL verify_v1();
