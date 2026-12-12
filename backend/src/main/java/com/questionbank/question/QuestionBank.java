package com.questionbank.question;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Profile("!test-offline")
class QuestionBank {
    record Filter(String keyword, Long stageId, Long subjectId, Long gradeId, Long sectionId, Long pointId,
                  Long primaryCategoryId, Long secondaryCategoryId, Integer sourceYear, Long schoolId,
                  BigDecimal minDifficulty, BigDecimal maxDifficulty, Long typeId, Integer page) {}
    record FilterOption(String id, String name) {}
    record Hit(String id, String text, String stage, String subject, String grade, String category,
               String type, Integer year, String school, BigDecimal difficulty) {}
    record Results(List<Hit> entries, long total, int page) {}
    record Published(String id, long versionNo, JsonNode content, JsonNode answer, JsonNode analysis,
                     List<Drafts.Option> options) {}
    private final JdbcClient db;
    private final JsonMapper json;

    QuestionBank(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @Transactional(readOnly = true)
    List<List<FilterOption>> classificationPaths() {
        return db.sql("""
                SELECT e.id,e.name,s.id,s.name,k.id,k.name,p.id,p.name,c.id,c.name
                FROM question_category c
                JOIN knowledge_point p ON p.id=c.knowledge_point_id
                JOIN knowledge_section k ON k.id=p.knowledge_section_id
                JOIN subject s ON s.id=k.subject_id JOIN education_stage e ON e.id=s.stage_id
                JOIN (
                    SELECT v.primary_category_id AS category_id FROM question q
                    JOIN question_version v ON v.id=q.current_version_id
                    WHERE q.is_deleted=0 AND v.status='APPROVED'
                    UNION
                    SELECT x.category_id FROM question q JOIN question_version v ON v.id=q.current_version_id
                    JOIN question_secondary_category x ON x.question_version_id=v.id
                    WHERE q.is_deleted=0 AND v.status='APPROVED'
                ) published ON published.category_id=c.id
                ORDER BY e.sort_order,e.id,s.sort_order,s.id,k.sort_order,k.id,p.sort_order,p.id,c.sort_order,c.id
                """).query((r, n) -> {
                    var path = new ArrayList<FilterOption>();
                    for (int i = 1; i <= 9; i += 2) path.add(new FilterOption(r.getString(i), r.getString(i + 1)));
                    return List.copyOf(path);
                }).list();
    }

    @Transactional(readOnly = true)
    Results search(Filter filter) {
        StringBuilder where = new StringBuilder("""
                FROM question q JOIN question_version v ON v.id=q.current_version_id AND v.question_id=q.id
                JOIN education_stage st ON st.id=v.stage_id JOIN subject s ON s.id=v.subject_id
                JOIN grade g ON g.id=v.min_grade_id JOIN question_type t ON t.id=v.question_type_id
                JOIN question_category c ON c.id=v.primary_category_id
                JOIN knowledge_point p ON p.id=c.knowledge_point_id
                LEFT JOIN school sc ON sc.id=v.school_id
                WHERE q.is_deleted=0 AND v.status='APPROVED'
                """);
        var params = new ArrayList<>();
        add(where, params, " AND v.stage_id=?", filter.stageId());
        add(where, params, " AND v.subject_id=?", filter.subjectId());
        add(where, params, " AND g.level_order <= (SELECT level_order FROM grade WHERE id=?)", filter.gradeId());
        add(where, params, " AND p.knowledge_section_id=?", filter.sectionId());
        add(where, params, " AND p.id=?", filter.pointId());
        add(where, params, " AND c.id=?", filter.primaryCategoryId());
        add(where, params, " AND EXISTS(SELECT 1 FROM question_secondary_category x"
                + " WHERE x.question_version_id=v.id AND x.category_id=?)", filter.secondaryCategoryId());
        add(where, params, " AND v.source_year=?", filter.sourceYear());
        add(where, params, " AND v.school_id=?", filter.schoolId());
        add(where, params, " AND v.question_type_id=?", filter.typeId());
        add(where, params, " AND v.difficulty>=?", filter.minDifficulty());
        add(where, params, " AND v.difficulty<=?", filter.maxDifficulty());
        if (filter.keyword() != null && !filter.keyword().isBlank()) {
            if (filter.keyword().length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关键词过长");
            String keyword = filter.keyword().strip();
            if (keyword.codePointCount(0, keyword.length()) == 1) {
                add(where, params, " AND LOCATE(?, v.content_text)>0", keyword);
            } else {
                add(where, params, " AND MATCH(v.content_text) AGAINST (? IN NATURAL LANGUAGE MODE)", keyword);
            }
        }
        int page = filter.page() == null ? 1 : Math.max(1, filter.page());
        long total = db.sql("SELECT COUNT(*) " + where).params(params).query(Long.class).single();
        params.add(30L * (page - 1));
        var hits = db.sql("""
                SELECT q.id,LEFT(v.content_text,160),st.name,s.name,g.name,c.name,t.name,
                    v.source_year,sc.name,v.difficulty
                """ + where + " ORDER BY q.id DESC LIMIT 30 OFFSET ?").params(params)
                .query((r, n) -> new Hit(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getString(6), r.getString(7), r.getObject(8, Integer.class),
                        r.getString(9), r.getBigDecimal(10))).list();
        return new Results(hits, total, page);
    }

    @Transactional(readOnly = true)
    Published published(long question) {
        return db.sql("""
                SELECT v.id,v.version_no,v.content,v.answer,v.analysis FROM question q
                JOIN question_version v ON v.id=q.current_version_id AND v.question_id=q.id
                WHERE q.id=? AND q.is_deleted=0 AND v.status='APPROVED'
                """).param(question).query((r, n) -> new Published(Long.toString(question), r.getLong(2),
                tree(r.getString(3)), tree(r.getString(4)), tree(r.getString(5)),
                db.sql("SELECT content,is_correct FROM question_option WHERE question_version_id=? ORDER BY position")
                        .param(r.getLong(1)).query((o, row) -> new Drafts.Option(tree(o.getString(1)), o.getBoolean(2))).list()))
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "已发布题目不存在"));
    }

    private JsonNode tree(String source) {
        return source == null ? null : json.readTree(source);
    }

    private static void add(StringBuilder where, List<Object> params, String clause, Object value) {
        if (value == null) return;
        where.append(clause);
        params.add(value);
    }
}
