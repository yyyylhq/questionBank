-- A subject belongs to exactly one stage. No grants are created by migration.
CREATE TABLE iam_user_subject_scope (
    user_role_id BIGINT NOT NULL,
    subject_id BIGINT NOT NULL,
    granted_by BIGINT NOT NULL,
    granted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_role_id, subject_id),
    KEY ix_scope_subject (subject_id),
    KEY ix_scope_actor (granted_by),
    CONSTRAINT fk_scope_assignment FOREIGN KEY (user_role_id) REFERENCES iam_user_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_scope_subject FOREIGN KEY (subject_id) REFERENCES subject (id) ON DELETE CASCADE,
    CONSTRAINT fk_scope_actor FOREIGN KEY (granted_by) REFERENCES iam_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
