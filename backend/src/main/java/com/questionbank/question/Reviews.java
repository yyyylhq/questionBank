package com.questionbank.question;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
class Reviews {
    record QueueItem(String questionId, String versionId, String text, String uploader, String submitter, String submittedAt) {}
    record Record(String versionId, String reviewer, String decision, String comment, String reviewedAt) {}

    private final JdbcClient db;

    Reviews(JdbcClient db) {
        this.db = db;
    }

    List<QueueItem> pending(Integer page, ReviewAccess.Reviewer reviewer) {
        String sql = """
                SELECT q.id,v.id,LEFT(v.content_text,120),author.username,submitter.username,v.submitted_at
                FROM question_version v JOIN question q ON q.id=v.question_id
                JOIN iam_user author ON author.id=v.created_by
                LEFT JOIN iam_user submitter ON submitter.id=v.submitted_by
                WHERE v.status='PENDING' AND q.is_deleted=0 AND (NOT ? OR (q.created_by<>? AND v.created_by<>?))
                AND %s
                ORDER BY v.submitted_at DESC,v.id DESC
                """.formatted(ReviewAccess.SUBJECT_ALLOWED);
        var query = db.sql(page == null ? sql : sql + " LIMIT 30 OFFSET ?")
                .params(reviewer.excludesOwn(), reviewer.id(), reviewer.id(), reviewer.admin(), reviewer.id());
        if (page != null) query.param(30L * (Math.max(page, 1) - 1));
        return query.query((r, n) -> new QueueItem(r.getString(1), r.getString(2), r.getString(3),
                r.getString(4), r.getString(5), r.getString(6))).list();
    }

    @Transactional
    void review(long question, long version, ReviewAccess.Reviewer reviewer, String decision, String comment) {
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "审核决定无效");
        }
        if (comment != null && comment.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "审核意见不能超过 2000 字");
        }
        long owner = db.sql("SELECT created_by FROM question WHERE id=? AND is_deleted=0 FOR UPDATE").param(question)
                .query(Long.class).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "题目不存在"));
        if (reviewer.excludesOwn() && owner == reviewer.id()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前审核范围不包含本人上传的题目");
        }
        // The conditional update locks the exact version and is atomic with its immutable review row.
        int changed = db.sql("""
                UPDATE question_version v SET status=? WHERE question_id=? AND id=? AND status='PENDING'
                    AND (NOT ? OR created_by<>?)
                    AND %s
                """.formatted(ReviewAccess.SUBJECT_ALLOWED))
                .params(decision, question, version, reviewer.excludesOwn(), reviewer.id(),
                        reviewer.admin(), reviewer.id()).update();
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "版本已无法审核");
        db.sql("INSERT INTO question_review(question_version_id,reviewed_by,decision,comment) VALUES (?,?,?,?)")
                .params(version, reviewer.id(), decision, comment).update();
        if ("APPROVED".equals(decision)) {
            db.sql("UPDATE question SET current_version_id=? WHERE id=?").params(version, question).update();
        }
    }

    List<HistoryItem> recent(long actor, boolean admin, int page) {
        return db.sql("""
                SELECT v.question_id,v.id,u.display_name,r.decision,r.comment,r.reviewed_at
                FROM question_review r JOIN question_version v ON v.id=r.question_version_id
                JOIN iam_user u ON u.id=r.reviewed_by
                WHERE (? OR r.reviewed_by=?) AND %s
                ORDER BY r.reviewed_at DESC,r.id DESC LIMIT 30 OFFSET ?
                """.formatted(ReviewAccess.SUBJECT_ALLOWED)).params(admin, actor, admin, actor, 30L * (Math.max(page, 1) - 1))
                .query((r, n) -> new HistoryItem(r.getString(1), r.getString(2), r.getString(3),
                        r.getString(4), r.getString(5), r.getString(6))).list();
    }

    record HistoryItem(String questionId, String versionId, String reviewer, String decision, String comment, String reviewedAt) {}

    List<Record> history(long question, long user, boolean admin) {
        return db.sql("""
                SELECT v.id,u.display_name,r.decision,r.comment,r.reviewed_at
                FROM question_review r JOIN question_version v ON v.id=r.question_version_id
                JOIN question q ON q.id=v.question_id JOIN iam_user u ON u.id=r.reviewed_by
                WHERE q.id=? AND q.is_deleted=0 AND (q.created_by=? OR ?)
                ORDER BY r.reviewed_at DESC,r.id DESC
                """).params(question, user, admin)
                .query((r, n) -> new Record(r.getString(1), r.getString(2), r.getString(3),
                        r.getString(4), r.getString(5))).list();
    }
}
