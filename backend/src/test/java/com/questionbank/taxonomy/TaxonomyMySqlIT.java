package com.questionbank.taxonomy;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.questionbank.taxonomy.dto.TaxonomyDtos.Details;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Node;
import com.questionbank.taxonomy.mapper.TaxonomyLevel;
import com.questionbank.taxonomy.service.TaxonomyService;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.service.IamUserService;
import com.questionbank.user.service.SubjectScopeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class TaxonomyMySqlIT {

    @Autowired TaxonomyService taxonomy;
    @Autowired IamUserService users;
    @Autowired SubjectScopeService scopes;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void readsStagesAndSubjectsWithCaseSensitiveManualCodes() {
        assertThat(taxonomy.stages(true, null)).extracting(Node::code).contains("JUNIOR", "SENIOR");
        var senior = taxonomy.createSubject(stage("SENIOR"), details("测试语文"), "TestA");
        var junior = taxonomy.createSubject(stage("JUNIOR"), details("测试语文"), "testa");
        assertThat(senior.code()).isEqualTo("TestA");
        assertThat(junior.code()).isEqualTo("testa");
        assertThat(taxonomy.children(TaxonomyLevel.SUBJECT, stage("SENIOR"), true, null))
                .extracting(Node::id).contains(senior.id()).doesNotContain(junior.id());
        assertThatThrownBy(() -> taxonomy.createSubject(stage("SENIOR"), details("测试语文"), "TestA"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThatThrownBy(() -> taxonomy.createSubject(stage("SENIOR"), details("数学"), "TestA-1"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
    }

    @Test
    void createsAndReadsAllLevelsWithFullCodesAndPaginatesSections() {
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("测试语文"), "TestA");
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), details("阅读"), null);
        var second = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), new Details("写作", 9L), null);
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("文章"), null);
        var category = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("细节"), null);
        assertThat(List.of(subject.code(), section.code(), point.code(), category.code()))
                .containsExactly("TestA", "TestA-0", "TestA-0-0", "TestA-0-0-0");
        var roots = taxonomy.tree(stage, subject.id(), true, null);
        assertThat(roots).hasSize(1);
        var root = roots.getFirst();
        var child = root.children().getFirst();
        var branch = child.children().getFirst();
        var leafParent = branch.children().getFirst();
        var leaf = leafParent.children().getFirst();
        assertThat(List.of(root.id(), child.id(), branch.id(), leafParent.id(), leaf.id()))
                .containsExactly(stage, subject.id(), section.id(), point.id(), category.id());
        assertThat(List.of(child.parentId(), branch.parentId(), leafParent.parentId(), leaf.parentId()))
                .containsExactly(stage, subject.id(), section.id(), point.id());
        var page = taxonomy.sections(subject.id(), true, 2, 1, null);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.records()).extracting(Node::id).containsExactly(second.id());
        assertThat(taxonomy.tree(stage("JUNIOR"), subject.id(), true, null)).isEmpty();
    }

    @Test
    void protectsStagesAndSubjectsAndAllowsOnlyEmptyDeletion() throws Exception {
        var admin = bearer("ADMIN");
        var stagePath = "/api/taxonomy/stages";
        var stage = taxonomy.createStage(details("测试学段"));
        var path = stagePath + "/" + stage.id();
        var subject = taxonomy.createSubject(stage.id(), details("数学"), "GZMath1");
        var subjectPath = "/api/taxonomy/subjects/" + subject.id();
        for (var role : List.of("UPLOADER", "REVIEWER")) {
            var token = bearer(role);
            mvc.perform(post(stagePath).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"其他学段\"}")).andExpect(status().isForbidden());
            mvc.perform(delete(path).header("Authorization", token)).andExpect(status().isForbidden());
            mvc.perform(delete(subjectPath).header("Authorization", token)).andExpect(status().isForbidden());
        }
        mvc.perform(delete(subjectPath).header("Authorization", admin)).andExpect(status().isOk());
        mvc.perform(delete(path).header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void createsHighSchoolSubjectWithManualCode() throws Exception {
        var admin = bearer("ADMIN");
        var path = "/api/taxonomy/stages/" + stage("SENIOR") + "/subjects";
        mvc.perform(post(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试数学\",\"code\":\"TestMath\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.code").value("TestMath"));
        mvc.perform(post(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试英语\",\"code\":\"TestMath\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsReferencedStageDeletion() throws Exception {
        mvc.perform(delete("/api/taxonomy/stages/" + stage("SENIOR")).header("Authorization", bearer("ADMIN")))
                .andExpect(status().isConflict());
    }

    @Test
    void restrictsTreeListsPaginationAndAllCreationPaths() throws Exception {
        long stage = stage("JUNIOR");
        var visible = taxonomy.createSubject(stage, details("授权学科"), "TestAllowed");
        var hidden = taxonomy.createSubject(stage, details("未授权学科"), "TestOther");
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, visible.id(), details("板块"), null);
        var hiddenSection = taxonomy.createChild(TaxonomyLevel.SECTION, hidden.id(), details("板块"), null);
        var hiddenPoint = taxonomy.createChild(TaxonomyLevel.POINT, hiddenSection.id(), details("知识点"), null);
        taxonomy.createChild(TaxonomyLevel.CATEGORY, hiddenPoint.id(), details("题型"), null);
        String base = "/api/taxonomy/";
        var empty = bearer("UPLOADER");
        for (String route : List.of("stages", "tree", "stages/" + stage + "/subjects")) {
            mvc.perform(get(base + route).header("Authorization", empty)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isEmpty());
        }
        for (String auth : List.of(bearer("UPLOADER", visible.id()), bearer("REVIEWER", visible.id()))) {
            mvc.perform(get(base + "tree").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].children.length()").value(1))
                    .andExpect(jsonPath("$.data[0].children[0].id").value((int) visible.id()));
            mvc.perform(get(base + "tree").param("subjectId", Long.toString(hidden.id())).header("Authorization", auth))
                    .andExpect(jsonPath("$.data").isEmpty());
            mvc.perform(get(base + "stages").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].id").value((int) stage));
            mvc.perform(get(base + "stages/" + stage + "/subjects").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.length()").value(1));
            mvc.perform(get(base + "sections").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.records[0].id").value((int) section.id()));
            for (String route : List.of("subjects/" + hidden.id() + "/sections",
                    "sections/" + hiddenSection.id() + "/points", "points/" + hiddenPoint.id() + "/categories")) {
                mvc.perform(get(base + route).header("Authorization", auth)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.data").isEmpty());
                mvc.perform(post(base + route).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"越权创建\"}")).andExpect(status().isForbidden());
            }
            mvc.perform(post(base + "sections/" + section.id() + "/points").header("Authorization", auth)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"范围内创建\"}"))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void enforcesWritePermissionsAndRejectsMoves() throws Exception {
        var admin = bearer("ADMIN");
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("测试语文"), "TestA");
        var uploader = bearer("UPLOADER", subject.id());
        var reviewer = bearer("REVIEWER", subject.id());
        var path = "/api/taxonomy/subjects/" + subject.id() + "/sections";
        for (var ordinary : List.of(uploader, reviewer)) {
            mvc.perform(post("/api/taxonomy/stages/" + stage + "/subjects").header("Authorization", ordinary).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"不能创建\",\"code\":\"MATH\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path).header("Authorization", ordinary).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"普通用户创建\"}"))
                    .andExpect(status().isCreated());
            mvc.perform(get(path).header("Authorization", ordinary)).andExpect(status().isOk());
        }
        mvc.perform(post(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"管理员创建\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("TestA-2"));
        var section = taxonomy.children(TaxonomyLevel.SECTION, subject.id(), true, null).getFirst();
        var writePath = "/api/taxonomy/sections/" + section.id();
        mvc.perform(put(writePath).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改父级\",\"subjectId\":999,\"code\":\"X-1\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(writePath).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"正当改名\",\"sortOrder\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.parentId").value(subject.id()))
                .andExpect(jsonPath("$.data.code").value(section.code()));
        for (var ordinary : List.of(uploader, reviewer)) {
            mvc.perform(delete(writePath).header("Authorization", ordinary)).andExpect(status().isForbidden());
        }
        mvc.perform(delete(writePath).header("Authorization", admin)).andExpect(status().isOk());
        assertThat(taxonomy.children(TaxonomyLevel.SECTION, subject.id(), true, null))
                .extracting(Node::name).containsExactlyInAnyOrder("普通用户创建", "管理员创建");
    }

    @Test
    void rejectsSectionDeletionWithInactivePoint() throws Exception {
        var subject = taxonomy.createSubject(stage("SENIOR"), details("测试科目"), "TestSection");
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), details("测试板块"), null);
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("测试知识点"), null);
        taxonomy.setStatus(TaxonomyLevel.POINT, point.id(), false);
        mvc.perform(delete("/api/taxonomy/sections/" + section.id()).header("Authorization", bearer("ADMIN")))
                .andExpect(status().isConflict());
        assertThat(taxonomy.children(TaxonomyLevel.SECTION, subject.id(), true, null)).contains(section);
    }

    @Test
    void disablesBottomUpAndPreservesPrimaryAndSecondaryQuestionReferences() throws Exception {
        var admin = bearer("ADMIN");
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("测试语文"), "TestA");
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), details("阅读"), null);
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("理解"), null);
        var uploader = bearer("UPLOADER", subject.id());
        var primary = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("主旨"), null);
        var secondary = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("细节"), null);
        var sectionStatus = "/api/taxonomy/sections/" + section.id() + "/status";
        var pointStatus = "/api/taxonomy/points/" + point.id() + "/status";
        for (String path : List.of(sectionStatus, pointStatus)) {
            mvc.perform(patch(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"active\":false}"))
                    .andExpect(status().isConflict());
        }

        long roleId = jdbc.queryForObject("SELECT id FROM iam_role WHERE code = 'ADMIN'", Long.class);
        long actor = users.create(1, new IamDtos.CreateUser("taxonomy-it-" + UUID.randomUUID(), "历史引用夹具",
                "Taxonomy-fixture-42", List.of(roleId))).id();
        jdbc.update("INSERT INTO question(created_by) VALUES (?)", actor);
        long questionId = jdbc.queryForObject("SELECT id FROM question WHERE created_by = ?", Long.class, actor);
        jdbc.update("""
                INSERT INTO question_version(question_id, version_no, stage_id, subject_id, primary_category_id,
                    min_grade_id, question_type_id, difficulty, content, content_text, created_by)
                VALUES (?, 1, ?, ?, ?, (SELECT id FROM grade WHERE code = 'S1'),
                    (SELECT id FROM question_type WHERE code = 'SHORT_ANSWER'), 0.5, JSON_OBJECT(), '', ?)
                """, questionId, stage, subject.id(), primary.id(), actor);
        long versionId = jdbc.queryForObject("SELECT id FROM question_version WHERE question_id = ?", Long.class, questionId);
        jdbc.update("INSERT INTO question_secondary_category(question_version_id, category_id) VALUES (?, ?)",
                versionId, secondary.id());

        for (String path : List.of("/api/taxonomy/categories/" + primary.id() + "/status",
                "/api/taxonomy/categories/" + secondary.id() + "/status", pointStatus, sectionStatus)) {
            mvc.perform(patch(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"active\":false}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        }
        assertThat(jdbc.queryForObject("SELECT primary_category_id FROM question_version WHERE id = ?",
                Long.class, versionId)).isEqualTo(primary.id());
        assertThat(jdbc.queryForObject("SELECT category_id FROM question_secondary_category WHERE question_version_id = ?",
                Long.class, versionId)).isEqualTo(secondary.id());
        mvc.perform(get("/api/taxonomy/tree").param("subjectId", Long.toString(subject.id()))
                        .header("Authorization", uploader))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].children[0].children").isEmpty());
        mvc.perform(get("/api/taxonomy/tree").param("subjectId", Long.toString(subject.id())).param("active", "false")
                        .header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].children[0].children[0].active").value(false));
        mvc.perform(patch(pointStatus).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/taxonomy/sections/{id}/points", section.id()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"不可新增\"}"))
                .andExpect(status().isConflict());
        mvc.perform(patch(sectionStatus).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true}"))
                .andExpect(status().isOk());
        var next = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("总结"), null);
        assertThat(next.code()).isEqualTo("TestA-0-1");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void serializesConcurrentNumberAllocationInMysql() throws Exception {
        assertThat(jdbc.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.13");
        var occupied = Set.copyOf(jdbc.queryForList("SELECT code FROM subject", String.class));
        // Isolated persistence fixture, never an approved subject mapping.
        String fixtureCode = IntStream.rangeClosed('B', 'Z').mapToObj(c -> Character.toString(c))
                .filter(candidate -> !occupied.contains(candidate)).findFirst().orElseThrow();
        String fixtureName = "taxonomy-it-" + UUID.randomUUID();
        long stageId = stage("SENIOR");
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var stmt = connection.prepareStatement("INSERT INTO subject (stage_id, code, name) VALUES (?, ?, ?)",
                    java.sql.Statement.RETURN_GENERATED_KEYS);
            stmt.setLong(1, stageId);
            stmt.setString(2, fixtureCode);
            stmt.setString(3, fixtureName);
            return stmt;
        }, key);
        long subjectId = java.util.Objects.requireNonNull(key.getKey()).longValue();

        try (var pool = Executors.newFixedThreadPool(8)) {
            int writers = 8;
            var ready = new CountDownLatch(writers);
            var start = new CountDownLatch(1);
            List<Future<Node>> jobs = IntStream.range(0, writers).mapToObj(index -> pool.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Writer start timeout");
                return taxonomy.createChild(TaxonomyLevel.SECTION, subjectId, details("并发板块 " + index), null);
            })).toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var actual = new java.util.HashSet<String>();
            for (var job : jobs) assertThat(actual.add(job.get(15, TimeUnit.SECONDS).code())).isTrue();
            assertThat(actual).isEqualTo(IntStream.range(0, writers).mapToObj(index -> fixtureCode + "-" + index)
                    .collect(Collectors.toSet()));
            assertThat(jdbc.queryForObject("SELECT next_child_no FROM subject WHERE id = ?", Long.class, subjectId))
                    .isEqualTo((long) writers);
        } finally {
            // Only rows owned by the fixture created above can be removed.
            jdbc.update("DELETE FROM knowledge_section WHERE subject_id = ?", subjectId);
            jdbc.update("DELETE FROM subject WHERE id = ? AND name = ?", subjectId, fixtureName);
        }
    }

    private String bearer(String role, Long... subjects) {
        var roleId = jdbc.queryForObject("SELECT id FROM iam_role WHERE code = ?", Long.class, role);
        var username = "taxonomy-it-" + UUID.randomUUID();
        long userId = users.create(1, new IamDtos.CreateUser(username, "分类测试账号", "Taxonomy-fixture-42",
                List.of(roleId))).id();
        if (subjects.length > 0) {
            scopes.replace(userId, userId, new IamDtos.SubjectScopes(
                    role.equals("UPLOADER") ? List.of(subjects) : List.of(),
                    role.equals("REVIEWER") ? List.of(subjects) : List.of()));
        }
        var token = "taxonomy-token-" + role + "-" + userId;
        var now = Instant.now();
        when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token).header("alg", "RS256")
                .subject(Long.toString(userId)).issuedAt(now).expiresAt(now.plusSeconds(60)).build());
        return "Bearer " + token;
    }

    private long stage(String code) {
        return jdbc.queryForObject("SELECT id FROM education_stage WHERE code = ?", Long.class, code);
    }

    private static Details details(String name) {
        return new Details(name, null);
    }
}
