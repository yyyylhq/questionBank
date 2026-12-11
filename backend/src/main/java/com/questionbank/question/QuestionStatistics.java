package com.questionbank.question;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
@Profile("!test-offline")
class QuestionStatistics {
    record Count(String label, long total) {}
    record Event(String questionId, String versionId, String actor, String operation, String at) {}
    record Statistics(long total, long published, List<Count> stages, List<Count> subjects, List<Count> grades,
                      List<Count> categories, List<Count> statuses, List<Count> uploaders, List<Count> reviewers,
                      List<Event> recent) {}
    private enum Dimension {
        STAGE("education_stage", "stage_id"), SUBJECT("subject", "subject_id"),
        GRADE("grade", "min_grade_id"), CATEGORY("question_category", "primary_category_id");

        final String table;
        final String column;

        Dimension(String table, String column) {
            this.table = table;
            this.column = column;
        }
    }

    private final JdbcClient db;

    QuestionStatistics(JdbcClient db) {
        this.db = db;
    }

    @Transactional(readOnly = true)
    Statistics statistics() {
        long total = db.sql("SELECT COUNT(*) FROM question WHERE is_deleted=0").query(Long.class).single();
        long published = db.sql("""
                SELECT COUNT(*) FROM question q JOIN question_version v ON v.id=q.current_version_id
                WHERE q.is_deleted=0 AND v.status='APPROVED'
                """).query(Long.class).single();
        var statuses = counts("""
                SELECT v.status,COUNT(*) FROM question_version v JOIN question q ON q.id=v.question_id
                WHERE q.is_deleted=0 GROUP BY v.status ORDER BY v.status
                """);
        var uploaders = counts("""
                SELECT u.display_name,COUNT(*) FROM question q JOIN iam_user u ON u.id=q.created_by
                WHERE q.is_deleted=0 GROUP BY u.id,u.display_name ORDER BY COUNT(*) DESC,u.id
                """);
        var reviewers = counts("""
                SELECT u.display_name,COUNT(*) FROM question_review r JOIN iam_user u ON u.id=r.reviewed_by
                GROUP BY u.id,u.display_name ORDER BY COUNT(*) DESC,u.id
                """);
        var recent = db.sql("""
                SELECT events.question_id,events.version_id,u.display_name,events.action,events.at FROM (
                    SELECT v.question_id,v.id AS version_id,v.created_by AS actor,'DRAFT_CREATED' AS action,v.created_at AS at
                        FROM question_version v
                    UNION ALL
                    SELECT v.question_id,v.id,NULL,'SUBMITTED',v.submitted_at FROM question_version v
                        WHERE v.submitted_at IS NOT NULL
                    UNION ALL
                    SELECT v.question_id,v.id,r.reviewed_by,r.decision,r.reviewed_at FROM question_review r
                        JOIN question_version v ON v.id=r.question_version_id
                ) events LEFT JOIN iam_user u ON u.id=events.actor
                ORDER BY events.at DESC,events.version_id DESC LIMIT 30
                """).query((r, n) -> new Event(r.getString(1), r.getString(2), r.getString(3),
                r.getString(4), r.getString(5))).list();
        return new Statistics(total, published, dimension(Dimension.STAGE),
                dimension(Dimension.SUBJECT), dimension(Dimension.GRADE), dimension(Dimension.CATEGORY), statuses,
                uploaders, reviewers, recent);
    }

    private List<Count> dimension(Dimension dimension) {
        return counts("""
                SELECT d.name,COUNT(*) FROM question q JOIN question_version v ON v.id=q.current_version_id
                JOIN %s d ON d.id=v.%s
                WHERE q.is_deleted=0 AND v.status='APPROVED'
                GROUP BY d.id,d.name ORDER BY COUNT(*) DESC,d.id
                """.formatted(dimension.table, dimension.column));
    }

    private List<Count> counts(String sql) {
        return db.sql(sql).query((r, n) -> new Count(r.getString(1), r.getLong(2))).list();
    }
}
