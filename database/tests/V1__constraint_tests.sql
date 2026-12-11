-- Run only on the dedicated question_bank test schema.
SET NAMES utf8mb4;
SET SESSION time_zone = '+00:00';

DELIMITER $$
CREATE PROCEDURE qb_v1_constraint_tests()
BEGIN
    IF VERSION() NOT LIKE '8.4.%' OR DATABASE() <> 'question_bank'
        OR @@SESSION.foreign_key_checks <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected MySQL 8.4 and question_bank with constraints enabled';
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
    VALUES ('qb_v1_test_fixture', 'fixture', '迁移验证');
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

    SET @phrase = '星河远航朗读理解练习题 orchard';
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
    VALUES ('qb-v1-test-fixture.png', 'fixture.png', 'image/png', 100, @fixture_user);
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

    SAVEPOINT before_constraint_probes;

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

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 3819 SET rejected = TRUE;
        UPDATE question_version SET difficulty = -0.001 WHERE id = @v2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'difficulty CHECK accepted -0.001';
        END IF;
    END;

    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 3819 SET rejected = TRUE;
        UPDATE question_version SET source_year = 999 WHERE id = @v2;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'source_year CHECK accepted 999';
        END IF;
    END;

    SET @junior = (SELECT id FROM education_stage WHERE code = 'JUNIOR');
    INSERT INTO subject (stage_id, code, name, next_child_no) VALUES (@junior, 'a', '语文', 1);
    SET @junior_subject = LAST_INSERT_ID();
    INSERT INTO knowledge_section (subject_id, code, name, next_child_no)
    VALUES (@junior_subject, 'a-0', '迁移验证板块', 1);
    SET @junior_section = LAST_INSERT_ID();
    INSERT INTO knowledge_point (knowledge_section_id, code, name, next_child_no)
    VALUES (@junior_section, 'a-0-0', '迁移验证知识点', 1);
    SET @junior_point = LAST_INSERT_ID();
    INSERT INTO question_category (knowledge_point_id, code, name)
    VALUES (@junior_point, 'a-0-0-0', '迁移验证题型');
    SET @junior_category = LAST_INSERT_ID();
    INSERT INTO question_version
        (question_id, version_no, stage_id, subject_id, primary_category_id, min_grade_id,
         question_type_id, difficulty, content, content_text, created_by)
    VALUES (@q2, 1, @junior, @junior_subject, @junior_category, @junior_grade,
            @choice, 0.500, @content, @phrase, @fixture_user);
    SET @junior_version = LAST_INSERT_ID();
    BEGIN
        DECLARE rejected BOOLEAN DEFAULT FALSE;
        DECLARE CONTINUE HANDLER FOR 1452 SET rejected = TRUE;
        UPDATE question_version SET min_grade_id = @senior_grade WHERE id = @junior_version;
        IF NOT rejected THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'junior version accepted senior grade';
        END IF;
    END;

    UPDATE question_version SET status = 'APPROVED' WHERE id = @v1;
    UPDATE question SET current_version_id = @v1 WHERE id = @q1;
    IF NOT EXISTS (SELECT 1 FROM question
        WHERE id = @q1 AND current_version_id = @v1 AND latest_version_id = @v3) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'valid version pointers not saved';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM question_secondary_category
        WHERE question_version_id = @v1 AND category_id = @secondary_category) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'valid secondary category not saved';
    END IF;
    ROLLBACK TO SAVEPOINT before_constraint_probes;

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

    SELECT COALESCE(MAX(MATCH(content_text) AGAINST ('"星河远航朗读理解练习题"' IN BOOLEAN MODE)), 0),
           COALESCE(MAX(MATCH(content_text) AGAINST ('星' IN BOOLEAN MODE)), 0),
           COALESCE(MAX(MATCH(content_text) AGAINST ('orchard' IN BOOLEAN MODE)), 0)
    INTO @multi_score, @single_score, @text_score
    FROM question_version WHERE id = @v1;

    START TRANSACTION;
    DELETE FROM question_version_resource WHERE question_version_id = @v1 AND file_resource_id = @resource;
    DELETE FROM question_secondary_category WHERE question_version_id = @v1 AND category_id = @secondary_category;
    DELETE FROM question_option WHERE id = @option AND question_version_id = @v1;
    UPDATE question SET latest_version_id = NULL, current_version_id = NULL
        WHERE id IN (@q1, @q2) AND created_by = @fixture_user;
    DELETE FROM question_version WHERE question_id IN (@q1, @q2) AND created_by = @fixture_user;
    DELETE FROM question WHERE id IN (@q1, @q2) AND created_by = @fixture_user;
    DELETE FROM file_resource WHERE id = @resource AND storage_key = 'qb-v1-test-fixture.png';
    DELETE FROM question_category WHERE id IN (@category, @secondary_category) AND knowledge_point_id = @point;
    DELETE FROM knowledge_point WHERE id = @point AND knowledge_section_id = @section;
    DELETE FROM knowledge_section WHERE id = @section AND subject_id = @subject;
    DELETE FROM subject WHERE id = @subject AND code = 'A';
    DELETE FROM iam_user WHERE id = @fixture_user AND username = 'qb_v1_test_fixture';
    COMMIT;

    SELECT VERSION() AS mysql_version, @@ngram_token_size AS ngram_token_size,
           @multi_score AS chinese_phrase_score, @single_score AS chinese_character_score,
           @text_score AS ordinary_text_score;
    SELECT 'PASS: metadata, seeds, version pointers, DRAFT/PENDING, grade, images, secondary category and CHECK probes' AS result;
    IF @multi_score <= 0 OR @text_score <= 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected phrase and ordinary-text full-text matches';
    END IF;
    SELECT 'PASS: Chinese phrase and ordinary-text full-text queries' AS result;
END$$
DELIMITER ;

CALL qb_v1_constraint_tests();
DROP PROCEDURE qb_v1_constraint_tests;
