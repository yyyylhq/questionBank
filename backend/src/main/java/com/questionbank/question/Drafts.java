package com.questionbank.question;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("!test-offline")
class Drafts {
    record Body(String primaryCategoryId, List<String> secondaryCategoryIds, String minGradeId,
                String questionTypeId, String schoolId, Integer sourceYear, BigDecimal difficulty,
                JsonNode content, JsonNode answer, JsonNode analysis, List<Option> options, String revision) {}
    record Option(JsonNode content, boolean correct) {}
    record Lookup(String id, String name, String code, String stageId) {}
    record Lookups(List<Lookup> grades, List<Lookup> types, List<Lookup> schools) {}
    record Draft(String questionId, String versionId, String status, long versionNo, Body body) {}
    record Summary(String questionId, String versionId, String status, String text,
                   String subject, String grade, String type, String uploader, String subjectId) {}
    private record Path(long stage, long subject) {}
    private record Document(String type, Long optionId, QuestionDocument.Data data) {}

    private final JdbcClient db;
    private final JsonMapper json;

    Drafts(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    List<Long> uploadSubjects(long user, boolean admin) {
        return db.sql("""
                SELECT s.id FROM subject s JOIN education_stage e ON e.id=s.stage_id
                WHERE s.is_active=1 AND e.is_active=1 AND (? OR EXISTS (
                    SELECT 1 FROM iam_user_subject_scope g JOIN iam_user_role ur ON ur.id=g.user_role_id
                    JOIN iam_role r ON r.id=ur.role_id
                    WHERE ur.user_id=? AND r.code='UPLOADER' AND g.subject_id=s.id
                ))
                """).params(admin, user).query(Long.class).list();
    }

    Lookups lookups() {
        return new Lookups(
                db.sql("SELECT id,name,code,stage_id FROM grade WHERE is_active=1 ORDER BY level_order")
                        .query((r, n) -> new Lookup(r.getString(1), r.getString(2), r.getString(3), r.getString(4))).list(),
                db.sql("SELECT id,name,code FROM question_type WHERE is_active=1 ORDER BY sort_order,id")
                        .query((r, n) -> new Lookup(r.getString(1), r.getString(2), r.getString(3), null)).list(),
                db.sql("SELECT id,name FROM school WHERE is_active=1 ORDER BY name,id")
                        .query((r, n) -> new Lookup(r.getString(1), r.getString(2), null, null)).list());
    }

    List<Summary> mine(long user, boolean admin, Integer page, String status) {
        if (status != null && !List.of("DRAFT", "PENDING", "APPROVED", "REJECTED").contains(status)) {
            throw bad("版本状态无效");
        }
        String sql = """
                SELECT q.id,v.id,v.status,LEFT(v.content_text,120),s.name,g.name,t.name,u.username,s.id
                FROM question q JOIN question_version v ON v.id=q.latest_version_id
                JOIN subject s ON s.id=v.subject_id
                JOIN grade g ON g.id=v.min_grade_id
                JOIN question_type t ON t.id=v.question_type_id
                JOIN iam_user u ON u.id=q.created_by
                WHERE (q.created_by=? OR ?) AND q.is_deleted=0 AND (? IS NULL OR v.status=?)
                ORDER BY q.id DESC
                """;
        var query = db.sql(page == null ? sql : sql + " LIMIT 30 OFFSET ?").params(user, admin, status, status);
        if (page != null) query.param(30L * (Math.max(1, page) - 1));
        return query.query((r, n) -> new Summary(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), r.getString(7), r.getString(8), r.getString(9))).list();
    }

    @Transactional
    Draft create(long user, boolean admin, Body body) {
        long question = insert("INSERT INTO question(created_by) VALUES (?)", user);
        long version = save(question, null, user, admin, body);
        db.sql("UPDATE question SET latest_version_id=? WHERE id=?").params(version, question).update();
        return read(question, version, user, false);
    }

    @Transactional
    Draft update(long question, long version, long user, boolean admin, Body body) {
        lockOwner(question, user, admin);
        var revision = db.sql("""
                SELECT updated_at FROM question_version WHERE id=? AND question_id=? AND status='DRAFT' FOR UPDATE
                """).params(version, question).query(LocalDateTime.class).optional()
                .orElseThrow(() -> conflict("仅可编辑草稿"));
        if (!revision.toString().equals(body.revision())) throw conflict("草稿已变更，请重新载入");
        save(question, version, user, admin, body);
        return read(question, version, user, admin);
    }

    @Transactional(readOnly = true)
    Draft read(long question, long version, long user, boolean admin) {
        var options = db.sql("""
                SELECT o.content,o.is_correct FROM question_option o WHERE o.question_version_id=? ORDER BY o.position
                """).param(version).query((r, n) -> new Option(json.readTree(r.getString(1)), r.getBoolean(2))).list();
        var secondary = db.sql("SELECT category_id FROM question_secondary_category WHERE question_version_id=? ORDER BY category_id")
                .param(version).query(String.class).list();
        return db.sql("""
                SELECT v.* FROM question_version v JOIN question q ON v.question_id=q.id
                WHERE q.id=? AND v.id=? AND q.is_deleted=0 AND (q.created_by=? OR ?)
                """).params(question, version, user, admin).query((r, n) -> new Draft(
                Long.toString(question), Long.toString(version), r.getString("status"), r.getLong("version_no"),
                new Body(r.getString("primary_category_id"), secondary, r.getString("min_grade_id"),
                        r.getString("question_type_id"), r.getString("school_id"), r.getObject("source_year", Integer.class),
                        r.getBigDecimal("difficulty"), json.readTree(r.getString("content")),
                        tree(r.getString("answer")), tree(r.getString("analysis")), options,
                        r.getObject("updated_at", LocalDateTime.class).toString())))
                .optional().orElseThrow(Drafts::missing);
    }

    record ReviewMetadata(String stage, String subject, String grade, String questionType, String school,
                          String owner, String author, String submitter, String createdAt, String versionCreatedAt,
                          String updatedAt, String submittedAt) {}
    record CategoryPath(String id, String code, String section, String point, String category) {}
    record PreviousReview(int versionNo, String reviewer, String decision, String comment, String reviewedAt) {}
    record ReviewDetail(String questionId, String versionId, String status, long versionNo, Body body,
                        ReviewMetadata metadata, List<CategoryPath> categories, List<PreviousReview> history) {}

    @Transactional(readOnly = true)
    ReviewDetail reviewDetail(long question, long version, ReviewAccess.Reviewer reviewer) {
        var metadata = db.sql("""
                SELECT e.name,s.name,g.name,t.name,sc.name,owner.username,author.username,submitter.username,
                       q.created_at,v.created_at,v.updated_at,v.submitted_at
                FROM question_version v JOIN question q ON q.id=v.question_id
                JOIN education_stage e ON e.id=v.stage_id JOIN subject s ON s.id=v.subject_id
                JOIN grade g ON g.id=v.min_grade_id JOIN question_type t ON t.id=v.question_type_id
                LEFT JOIN school sc ON sc.id=v.school_id
                JOIN iam_user owner ON owner.id=q.created_by JOIN iam_user author ON author.id=v.created_by
                LEFT JOIN iam_user submitter ON submitter.id=v.submitted_by
                WHERE q.id=? AND v.id=? AND q.is_deleted=0 AND v.status='PENDING'
                    AND (NOT ? OR (q.created_by<>? AND v.created_by<>?))
                    AND %s
                """.formatted(ReviewAccess.SUBJECT_ALLOWED))
                .params(question, version, reviewer.excludesOwn(), reviewer.id(), reviewer.id(),
                        reviewer.admin(), reviewer.id())
                .query((r, n) -> new ReviewMetadata(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getString(6), r.getString(7), r.getString(8), r.getString(9),
                        r.getString(10), r.getString(11), r.getString(12))).optional().orElseThrow(Drafts::missing);
        var draft = read(question, version, reviewer.id(), true);
        var categories = db.sql("""
                SELECT c.id,c.code,k.name,p.name,c.name FROM question_category c
                JOIN knowledge_point p ON p.id=c.knowledge_point_id
                JOIN knowledge_section k ON k.id=p.knowledge_section_id
                WHERE c.id=? OR c.id IN (
                    SELECT category_id FROM question_secondary_category WHERE question_version_id=?
                ) ORDER BY c.id
                """).params(Long.parseLong(draft.body().primaryCategoryId()), version)
                .query((r, n) -> new CategoryPath(r.getString(1), r.getString(2), r.getString(3),
                        r.getString(4), r.getString(5))).list();
        var history = db.sql("""
                SELECT v.version_no,u.username,r.decision,r.comment,r.reviewed_at
                FROM question_review r JOIN question_version v ON v.id=r.question_version_id
                JOIN iam_user u ON u.id=r.reviewed_by
                WHERE v.question_id=? AND v.version_no<? AND (? OR r.reviewed_by=?) AND %s
                ORDER BY v.version_no DESC
                """.formatted(ReviewAccess.SUBJECT_ALLOWED))
                .params(question, draft.versionNo(), reviewer.admin(), reviewer.id(), reviewer.admin(), reviewer.id())
                .query((r, n) -> new PreviousReview(r.getInt(1), r.getString(2), r.getString(3),
                        r.getString(4), r.getString(5))).list();
        return new ReviewDetail(draft.questionId(), draft.versionId(), draft.status(), draft.versionNo(),
                draft.body(), metadata, categories, history);
    }

    @Transactional(readOnly = true)
    List<DraftVersion> versions(long question, long user, boolean admin) {
        return db.sql("""
                SELECT v.id,v.version_no,v.status,v.updated_at,q.latest_version_id=v.id,q.current_version_id=v.id
                FROM question_version v JOIN question q ON q.id=v.question_id
                WHERE q.id=? AND q.is_deleted=0 AND (q.created_by=? OR ?)
                ORDER BY v.version_no DESC
                """).params(question, user, admin)
                .query((r, n) -> new DraftVersion(r.getString(1), r.getLong(2), r.getString(3),
                        r.getObject(4, LocalDateTime.class).toString(), r.getBoolean(5), r.getBoolean(6))).list();
    }

    record DraftVersion(String id, long number, String status, String updatedAt, boolean latest, boolean current) {}

    @Transactional
    Draft copy(long question, long source, long user, boolean admin, boolean newQuestion) {
        lockOwner(question, user, admin);
        var original = read(question, source, user, admin);
        if (newQuestion) question = insert("INSERT INTO question(created_by) VALUES (?)", user);
        long number = db.sql("SELECT COALESCE(MAX(version_no),0)+1 FROM question_version WHERE question_id=?")
                .param(question).query(Long.class).single();
        long version = save(question, null, user, admin, original.body(), number, source);
        db.sql("UPDATE question SET latest_version_id=? WHERE id=?").params(version, question).update();
        return read(question, version, user, admin);
    }

    @Transactional
    Draft submit(long question, long version, long user, boolean admin, String revision) {
        lockOwner(question, user, admin);
        db.sql("SELECT id FROM question_version WHERE id=? AND question_id=? FOR UPDATE")
                .params(version, question).query(Long.class).optional().orElseThrow(Drafts::missing);
        var current = read(question, version, user, admin);
        if (!current.status().equals("DRAFT") || !current.body().revision().equals(revision)) {
            throw conflict("草稿状态或修订已变更");
        }
        if (db.sql("SELECT latest_version_id FROM question WHERE id=?").param(question)
                .query(Long.class).single() != version) throw conflict("只有最新创建的草稿可以提交");
        if (db.sql("SELECT id FROM question_version WHERE question_id=? AND pending_slot=1 FOR UPDATE")
                .param(question).query(Long.class).optional().isPresent()) throw conflict("本题已有待审版本");
        var body = current.body();
        if (!substantive(body.content())) throw bad("题干不能为空");
        String code = db.sql("SELECT code FROM question_type WHERE id=?").param(QuestionDocument.id(body.questionTypeId()))
                .query(String.class).single();
        if (code.equals("SINGLE_CHOICE") || code.equals("MULTIPLE_CHOICE")) {
            long correct = body.options().stream().filter(Option::correct).count();
            if (body.options().size() < 2 || correct == 0 || (code.equals("SINGLE_CHOICE") && correct != 1)
                    || body.options().stream().anyMatch(option -> !substantive(option.content()))) {
                throw bad("请填写至少两个有效选项并检查正确答案数量");
            }
        } else if (!substantive(body.answer())) {
            throw bad("参考答案不能为空");
        }
        // Revalidate the entire snapshot and its current taxonomy and resource state while the question is locked.
        save(question, version, user, admin, body);
        db.sql("UPDATE question_version SET status='PENDING',submitted_at=CURRENT_TIMESTAMP(6),submitted_by=? WHERE id=? AND status='DRAFT'")
                .params(user, version).update();
        return read(question, version, user, admin);
    }

    private boolean substantive(JsonNode node) {
        if (node == null || node.isNull()) return false;
        String type = node.path("type").asString("");
        if (type.equals("text")) return !node.path("text").asString("").isBlank();
        if (type.equals("image") || type.equals("inlineMath") || type.equals("blockMath")) return true;
        for (var child : node.path("content")) {
            if (substantive(child)) return true;
        }
        return false;
    }

    private void lockOwner(long question, long user, boolean admin) {
        var owner = db.sql("SELECT created_by FROM question WHERE id=? AND is_deleted=0 FOR UPDATE").param(question)
                .query(Long.class).optional().orElseThrow(Drafts::missing);
        if (!admin && owner != user) throw missing();
    }

    private long save(long question, Long version, long user, boolean admin, Body body) {
        return save(question, version, user, admin, body, 1, version);
    }

    private long save(long question, Long version, long user, boolean admin, Body body, long number, Long resourceSource) {
        long primary = QuestionDocument.id(body.primaryCategoryId());
        Path path = path(primary);
        if (!admin) {
            requireUploadScope(user, path.subject());
            if (version != null) {
                long previous = db.sql("SELECT subject_id FROM question_version WHERE id=? FOR SHARE")
                        .param(version).query(Long.class).single();
                if (previous != path.subject()) requireUploadScope(user, previous);
            }
        }
        var secondary = new TreeSet<Long>();
        if (body.secondaryCategoryIds() != null) {
            if (body.secondaryCategoryIds().size() > 100) throw bad("副题型过多");
            for (String raw : body.secondaryCategoryIds()) {
                long id = QuestionDocument.id(raw);
                if (id == primary || !secondary.add(id) || !path.equals(path(id))) {
                    throw bad("副题型必须同学段同科目，且不能重复或与主题型相同");
                }
            }
        }
        long grade = QuestionDocument.id(body.minGradeId());
        requireRow("SELECT id FROM grade WHERE id=? AND stage_id=? AND is_active=1 FOR SHARE", grade, path.stage());
        long type = QuestionDocument.id(body.questionTypeId());
        String code = db.sql("SELECT code FROM question_type WHERE id=? AND is_active=1 FOR SHARE").param(type)
                .query(String.class).optional().orElseThrow(() -> bad("作答形式不可用"));
        Long school = body.schoolId() == null ? null : QuestionDocument.id(body.schoolId());
        if (school != null) requireRow("SELECT id FROM school WHERE id=? AND is_active=1 FOR SHARE", school);
        var difficulty = body.difficulty();
        if (difficulty == null || difficulty.signum() < 0 || difficulty.compareTo(BigDecimal.ONE) > 0
                || difficulty.stripTrailingZeros().scale() > 3) throw bad("难度须在 0 至 1，最多三位小数");
        if (body.sourceYear() != null && (body.sourceYear() < 1000 || body.sourceYear() > 9999)) {
            throw bad("来源年份须为四位年份");
        }

        var options = body.options() == null ? List.<Option>of() : body.options();
        boolean choice = code.equals("SINGLE_CHOICE") || code.equals("MULTIPLE_CHOICE");
        if (options.size() > 100 || (choice && body.answer() != null && !body.answer().isNull())
                || (!choice && !options.isEmpty())) throw bad("选项或答案与作答形式不一致");
        var content = QuestionDocument.read(body.content());
        var answer = optional(body.answer());
        var analysis = optional(body.analysis());
        var optionDocs = new ArrayList<QuestionDocument.Data>();
        var attachments = new TreeSet<Long>(content.images());
        attachments.addAll(answer.images());
        attachments.addAll(analysis.images());
        for (var option : options) {
            if (option == null) throw bad("选项不能为空");
            var data = QuestionDocument.read(option.content());
            optionDocs.add(data);
            attachments.addAll(data.images());
        }
        for (long id : attachments) {
            requireRow("""
                    SELECT id FROM file_resource WHERE id=? AND storage_status='AVAILABLE'
                        AND (uploaded_by=? OR EXISTS (
                            SELECT 1 FROM question_version_resource r WHERE r.question_version_id=? AND r.file_resource_id=file_resource.id
                        )) FOR UPDATE
                    """, id, user, resourceSource);
        }

        if (version == null) {
            version = insert("""
                    INSERT INTO question_version(question_id,version_no,created_by,stage_id,subject_id,primary_category_id,
                    min_grade_id,question_type_id,school_id,source_year,difficulty,content,answer,analysis,content_text)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, question, number, user, path.stage(), path.subject(), primary, grade, type, school, body.sourceYear(),
                    difficulty, encode(body.content()), encode(body.answer()), encode(body.analysis()), content.text());
        } else {
            db.sql("""
                    UPDATE question_version SET stage_id=?,subject_id=?,primary_category_id=?,min_grade_id=?,
                    question_type_id=?,school_id=?,source_year=?,difficulty=?,content=?,answer=?,analysis=?,content_text=?,
                    updated_at=GREATEST(CURRENT_TIMESTAMP(6), updated_at + INTERVAL 1 MICROSECOND) WHERE id=?
                    """).params(path.stage(), path.subject(), primary, grade, type, school, body.sourceYear(),
                    difficulty, encode(body.content()), encode(body.answer()), encode(body.analysis()), content.text(), version).update();
            db.sql("DELETE FROM question_version_resource WHERE question_version_id=?").param(version).update();
            db.sql("DELETE FROM question_option WHERE question_version_id=?").param(version).update();
            db.sql("DELETE FROM question_secondary_category WHERE question_version_id=?").param(version).update();
        }

        for (long id : secondary) {
            db.sql("INSERT INTO question_secondary_category(question_version_id,category_id) VALUES (?,?)")
                    .params(version, id).update();
        }
        link(version, new Document("CONTENT", null, content));
        link(version, new Document("ANSWER", null, answer));
        link(version, new Document("ANALYSIS", null, analysis));
        for (int index = 0; index < options.size(); index++) {
            var option = options.get(index);
            long id = insert("INSERT INTO question_option(question_version_id,position,content,is_correct) VALUES (?,?,?,?)",
                    version, index + 1, encode(option.content()), option.correct());
            link(version, new Document("OPTION", id, optionDocs.get(index)));
        }
        return version;
    }

    private void link(long version, Document document) {
        for (long id : document.data().images()) {
            db.sql("""
                    INSERT INTO question_version_resource(question_version_id,file_resource_id,document_type,option_id)
                    VALUES (?,?,?,?)
                    """).params(version, id, document.type(), document.optionId()).update();
        }
    }

    private void requireUploadScope(long user, long subject) {
        if (db.sql("""
                SELECT g.subject_id FROM iam_user_subject_scope g JOIN iam_user_role ur ON ur.id=g.user_role_id
                JOIN iam_role r ON r.id=ur.role_id
                WHERE ur.user_id=? AND r.code='UPLOADER' AND g.subject_id=? FOR SHARE
                """).params(user, subject).query(Long.class).optional().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "没有该学段和科目的上传权限，请联系管理员授权。");
        }
    }

    private Path path(long category) {
        return db.sql("""
                SELECT s.stage_id,s.id FROM question_category c JOIN knowledge_point p ON p.id=c.knowledge_point_id
                JOIN knowledge_section k ON k.id=p.knowledge_section_id JOIN subject s ON s.id=k.subject_id
                JOIN education_stage e ON e.id=s.stage_id
                WHERE c.id=? AND c.is_active=1 AND p.is_active=1 AND k.is_active=1 AND s.is_active=1 AND e.is_active=1
                FOR SHARE
                """).param(category).query((r, n) -> new Path(r.getLong(1), r.getLong(2)))
                .optional().orElseThrow(() -> bad("分类路径不可用"));
    }

    private void requireRow(String sql, Object... args) {
        if (db.sql(sql).params(args).query(Long.class).optional().isEmpty()) throw bad("存在不可用或不匹配的关联");
    }

    private long insert(String sql, Object... args) {
        var key = new GeneratedKeyHolder();
        db.sql(sql).params(args).update(key, "id");
        return key.getKey().longValue();
    }

    private QuestionDocument.Data optional(JsonNode value) {
        return value == null || value.isNull() ? new QuestionDocument.Data("", java.util.Set.of())
                : QuestionDocument.read(value);
    }

    private String encode(JsonNode value) {
        return value == null || value.isNull() ? null : json.writeValueAsString(value);
    }

    private JsonNode tree(String value) {
        return value == null ? null : json.readTree(value);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "题目版本不存在");
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
