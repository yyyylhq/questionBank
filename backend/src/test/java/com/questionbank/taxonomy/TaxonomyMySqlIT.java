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
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void readsStagesAndSubjectsWithCaseSensitiveApprovedCodes() {
        assertThat(taxonomy.stages(true)).extracting(Node::code).containsExactlyInAnyOrder("JUNIOR", "SENIOR");
        var senior = taxonomy.createSubject(stage("SENIOR"), details("语文"));
        var junior = taxonomy.createSubject(stage("JUNIOR"), details("语文"));
        assertThat(senior.code()).isEqualTo("A");
        assertThat(junior.code()).isEqualTo("a");
        assertThat(taxonomy.children(TaxonomyLevel.SUBJECT, stage("SENIOR"), true))
                .extracting(Node::id).contains(senior.id()).doesNotContain(junior.id());
        assertThatThrownBy(() -> taxonomy.createSubject(stage("SENIOR"), details("语文")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThatThrownBy(() -> taxonomy.createSubject(stage("SENIOR"), details("未核定科目")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
    }

    @Test
    void createsAndReadsAllLevelsWithFullCodesAndPaginatesSections() {
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("语文"));
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), details("阅读"));
        var second = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), new Details("写作", 9L));
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("文章"));
        var category = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("细节"));
        assertThat(List.of(subject.code(), section.code(), point.code(), category.code()))
                .containsExactly("A", "A-0", "A-0-0", "A-0-0-0");
        var roots = taxonomy.tree(stage, subject.id(), true);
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
        var page = taxonomy.sections(subject.id(), true, 2, 1);
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.records()).extracting(Node::id).containsExactly(second.id());
        assertThat(taxonomy.tree(stage("JUNIOR"), subject.id(), true)).isEmpty();
    }

    @Test
    void enforcesWritePermissionsAndRejectsMovesOrPhysicalDelete() throws Exception {
        var admin = bearer("ADMIN");
        var uploader = bearer("UPLOADER");
        var reviewer = bearer("REVIEWER");
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("语文"));
        var path = "/api/taxonomy/subjects/" + subject.id() + "/sections";
        for (var ordinary : List.of(uploader, reviewer)) {
            mvc.perform(post(path).header("Authorization", ordinary).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"不能创建\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization", ordinary)).andExpect(status().isOk());
        }
        mvc.perform(post(path).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"管理员创建\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("A-0"));
        var section = taxonomy.children(TaxonomyLevel.SECTION, subject.id(), true).getFirst();
        var writePath = "/api/taxonomy/sections/" + section.id();
        mvc.perform(put(writePath).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改父级\",\"subjectId\":999,\"code\":\"X-1\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(writePath).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"正当改名\",\"sortOrder\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.parentId").value(subject.id()))
                .andExpect(jsonPath("$.data.code").value(section.code()));
        mvc.perform(delete(writePath).header("Authorization", admin))
                .andExpect(status().isMethodNotAllowed());
        assertThat(taxonomy.children(TaxonomyLevel.SECTION, subject.id(), true))
                .extracting(Node::name).containsExactly("正当改名");
    }

    @Test
    void disablesBottomUpAndPreservesPrimaryAndSecondaryQuestionReferences() throws Exception {
        var admin = bearer("ADMIN");
        var uploader = bearer("UPLOADER");
        long stage = stage("SENIOR");
        var subject = taxonomy.createSubject(stage, details("语文"));
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject.id(), details("阅读"));
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("理解"));
        var primary = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("主旨"));
        var secondary = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), details("细节"));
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
        var next = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), details("总结"));
        assertThat(next.code()).isEqualTo("A-0-1");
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
                return taxonomy.createChild(TaxonomyLevel.SECTION, subjectId, details("并发板块 " + index));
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

    private String bearer(String role) {
        var roleId = jdbc.queryForObject("SELECT id FROM iam_role WHERE code = ?", Long.class, role);
        var username = "taxonomy-it-" + UUID.randomUUID();
        long userId = users.create(1, new IamDtos.CreateUser(username, "分类测试账号", "Taxonomy-fixture-42",
                List.of(roleId))).id();
        var token = "taxonomy-token-" + role;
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
