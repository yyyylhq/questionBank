-- Historical versions have no recorded submitter. Do not infer it from the author.
ALTER TABLE question_version
    ADD COLUMN submitted_by BIGINT NULL AFTER submitted_at,
    ADD CONSTRAINT fk_question_version_submitter FOREIGN KEY (submitted_by) REFERENCES iam_user(id);
