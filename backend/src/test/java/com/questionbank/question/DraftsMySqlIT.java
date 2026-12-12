package com.questionbank.question;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.questionbank.taxonomy.dto.TaxonomyDtos.Details;
import com.questionbank.taxonomy.mapper.TaxonomyLevel;
import com.questionbank.taxonomy.service.TaxonomyService;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.service.IamUserService;
import com.questionbank.user.service.SubjectScopeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class DraftsMySqlIT {
    @Autowired SubjectScopeService scopes;
    @Autowired Drafts drafts;
    @Autowired MockMvc mvc;
    @Autowired Reviews reviews;
    @Autowired QuestionBank bank;
    @Autowired QuestionStatistics statistics;
    @Autowired TaxonomyService taxonomy;
    @Autowired IamUserService users;
    @Autowired JdbcClient db;
    @Autowired JsonMapper json;
    @Autowired PlatformTransactionManager transactions;
    @TempDir Path images;

    @Test
    void createsAndUpdatesDraftWithImageReferences() throws Exception {
        var token = UUID.randomUUID().toString().substring(0, 8);
        var actor = users.create(1, new IamDtos.CreateUser("draftit" + token, "Draft IT", "DraftIT!Password32",
                List.of(id("SELECT id FROM iam_role WHERE code='UPLOADER'"))));
        long user = Long.parseLong(actor.id().toString());
        long stage = id("SELECT id FROM education_stage WHERE code='SENIOR'");
        long subject = db.sql("SELECT id FROM subject WHERE stage_id=? AND code='A'").param(stage).query(Long.class)
                .optional().orElseGet(() -> taxonomy.createSubject(stage, new Details("语文", 0L), "A").id());
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject, new Details("IT section " + token, 0L), null);
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), new Details("IT point " + token, 0L), null);
        var category = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), new Details("IT category " + token, 0L), null);
        long grade = id("SELECT id FROM grade WHERE code='S1'");
        long type = id("SELECT id FROM question_type WHERE code='SHORT_ANSWER'");
        var files = new ImageResources(db, new LocalImageStorage(images.toString()), transactions);
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jWyoAAAAASUVORK5CYII=");
        long image = Long.parseLong(files.upload(user, "test-" + token + ".png", png));
        assertThat(files.read(image, user, false, null).bytes()).containsExactly(png);
        assertThatThrownBy(() -> files.read(image, user + 1, false, null))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        var text = json.readTree("""
                {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"草稿集成测试"}]},
                {"type":"image","attrs":{"resourceId":"%d"}}]}
                """.formatted(image));
        var input = new Drafts.Body(Long.toString(category.id()), List.of(), Long.toString(grade),
                Long.toString(type), null, null, new BigDecimal("0.500"), text, null, null, List.of(), null);
        assertThat(drafts.uploadSubjects(user, false)).isEmpty();
        assertThatThrownBy(() -> drafts.create(user, false, input))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        scopes.replace(user, user, new IamDtos.SubjectScopes(List.of(subject), List.of()));
        var draft = drafts.create(user, false, input);
        assertThat(db.sql("SELECT COUNT(*) FROM question_version_resource WHERE question_version_id=?")
                .param(Long.valueOf(draft.versionId())).query(Integer.class).single()).isEqualTo(1);
        assertThat(drafts.mine(user, false, 1, null)).hasSize(1);
        assertThat(drafts.mine(-1L, false, null, null)).isEmpty();
        assertThat(drafts.mine(-1L, true, null, null)).extracting(Drafts.Summary::questionId)
                .contains(draft.questionId());
        var body = draft.body();
        var edited = new Drafts.Body(body.primaryCategoryId(), body.secondaryCategoryIds(), body.minGradeId(),
                body.questionTypeId(), null, null, body.difficulty(),
                json.readTree("{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\"}]}"),
                null, null, List.of(), body.revision());
        long question = Long.parseLong(draft.questionId());
        long version = Long.parseLong(draft.versionId());
        assertThat(drafts.update(question, version, user, false, edited).body().revision())
                .isNotEqualTo(body.revision());
        assertThat(db.sql("SELECT COUNT(*) FROM question_version_resource WHERE question_version_id=?")
                .param(version).query(Integer.class).single()).isZero();
        assertThatThrownBy(() -> drafts.update(question, version, user, false, edited))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");

        var latest = drafts.read(question, version, user, false);
        var complete = new Drafts.Body(body.primaryCategoryId(), body.secondaryCategoryIds(), body.minGradeId(),
                body.questionTypeId(), null, null, body.difficulty(), text, text, null, List.of(), latest.body().revision());
        var ready = drafts.update(question, version, user, false, complete);
        var admin = users.create(1, new IamDtos.CreateUser("admin" + token, "Admin IT", "DraftIT!Password32", List.of()));
        var reviewer = users.create(1, new IamDtos.CreateUser("review" + token, "Reviewer IT", "DraftIT!Password32",
                List.of(id("SELECT id FROM iam_role WHERE code='REVIEWER'"))));
        var adminAuth = jwt().jwt(t -> t.subject(admin.id().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var reviewerAuth = jwt().jwt(t -> t.subject(reviewer.id().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_REVIEWER"));
        var path = "/api/questions/" + question + "/versions/" + version;
        mvc.perform(post(path + "/submit").with(adminAuth).contentType("application/json")
                .content(json.writeValueAsString(new DraftController.Submit(ready.body().revision()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"));
        long otherStage = id("SELECT id FROM education_stage WHERE code='JUNIOR'");
        var otherSubject = taxonomy.createSubject(otherStage, new Details("权限测试" + token, 0L), "S" + token);
        scopes.replace(admin.id(), reviewer.id(), new IamDtos.SubjectScopes(List.of(), List.of(otherSubject.id())));
        mvc.perform(get("/api/reviews/pending").with(reviewerAuth)).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get("/api/reviews/pending/" + question + "/" + version).with(reviewerAuth))
                .andExpect(status().isNotFound());
        mvc.perform(post(path + "/review").with(reviewerAuth).contentType("application/json")
                .content(json.writeValueAsString(new ReviewController.Decision("REJECTED", "禁止跨范围审核"))))
                .andExpect(status().isConflict());
        var restricted = new ReviewAccess.Reviewer(reviewer.id(), true, false);
        assertThatThrownBy(() -> files.read(image, reviewer.id(), false, restricted))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        scopes.replace(admin.id(), reviewer.id(), new IamDtos.SubjectScopes(List.of(), List.of(subject)));
        assertThat(files.read(image, reviewer.id(), false, restricted).bytes()).containsExactly(png);
        mvc.perform(get("/api/reviews/pending").with(reviewerAuth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].questionId").value(draft.questionId()))
                .andExpect(jsonPath("$.data[0].submitter").value("admin" + token))
                .andExpect(jsonPath("$.data[0].uploader").value("draftit" + token));
        mvc.perform(get("/api/reviews/pending/" + question + "/" + version).with(reviewerAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.metadata.stage").value("高中"))
                .andExpect(jsonPath("$.data.metadata.submitter").value("admin" + token))
                .andExpect(jsonPath("$.data.metadata.author").value("draftit" + token))
                .andExpect(jsonPath("$.data.categories[0].category").value(category.name()))
                .andExpect(jsonPath("$.data.categories[0].point").value(point.name()))
                .andExpect(jsonPath("$.data.categories[0].section").value(section.name()));
        mvc.perform(get("/api/auth/me/permissions").with(reviewerAuth))
                .andExpect(jsonPath("$.data.reviewEnabled").value(true))
                .andExpect(jsonPath("$.data.grants[0].role").value("REVIEWER"))
                .andExpect(jsonPath("$.data.grants[0].stage").value("高中"));
        scopes.replace(admin.id(), user, new IamDtos.SubjectScopes(List.of(otherSubject.id()), List.of()));
        assertThatThrownBy(() -> drafts.copy(question, version, user, false, true))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        scopes.replace(admin.id(), user, new IamDtos.SubjectScopes(List.of(subject), List.of()));
        var newer = drafts.copy(question, version, user, false, false);
        assertThat(newer.versionNo()).isEqualTo(2);
        assertThatThrownBy(() -> drafts.submit(question, Long.parseLong(newer.versionId()), user, false, newer.body().revision()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        mvc.perform(post(path + "/review").with(reviewerAuth).contentType("application/json")
                .content(json.writeValueAsString(new ReviewController.Decision("APPROVED", "集成测试"))))
                .andExpect(status().isOk());
        assertThat(drafts.versions(question, user, false)).satisfiesExactly(
                item -> { assertThat(item.latest()).isTrue(); assertThat(item.current()).isFalse(); },
                item -> { assertThat(item.latest()).isFalse(); assertThat(item.current()).isTrue(); });
        assertThat(reviews.history(question, user, false)).singleElement().satisfies(
                item -> assertThat(item.decision()).isEqualTo("APPROVED"));
        assertThat(bank.published(question).versionNo()).isEqualTo(1);
        assertThat(bank.classificationPaths()).anyMatch(pathNodes ->
                pathNodes.getLast().id().equals(Long.toString(category.id())));
        var filter = new QuestionBank.Filter("稿", stage, subject, grade, section.id(), point.id(), category.id(), null,
                null, null, new BigDecimal("0.4"), new BigDecimal("0.6"), type, 1);
        assertThat(bank.search(filter).entries()).singleElement().satisfies(
                hit -> assertThat(hit.id()).isEqualTo(draft.questionId()));
        assertThat(statistics.statistics().published()).isPositive();
        assertThat(files.read(image, user + 1, false, null).bytes()).containsExactly(png);
        assertThat(files.reclaim(image)).isFalse();
        drafts.submit(question, Long.parseLong(newer.versionId()), user, false, newer.body().revision());
        mvc.perform(get("/api/reviews/pending/" + question + "/" + newer.versionId()).with(reviewerAuth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.history[0].comment").value("集成测试"));



    }

    @Test
    void reclaimsOnlyEligibleUnreferencedImages() {
        var token = UUID.randomUUID().toString().substring(0, 8);
        long user = users.create(1, new IamDtos.CreateUser("imageit" + token, "Image IT", "ImageIT!Password32", List.of())).id();
        var storage = new LocalImageStorage(images.toString());
        var files = new ImageResources(db, storage, transactions);
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jWyoAAAAASUVORK5CYII=");
        long id = Long.parseLong(files.upload(user, "unreferenced.png", png));
        String key = db.sql("SELECT storage_key FROM file_resource WHERE id=?").param(id).query(String.class).single();
        assertThat(files.reclaim(id)).isFalse();
        db.sql("UPDATE file_resource SET updated_at=CURRENT_TIMESTAMP(6)-INTERVAL 25 HOUR WHERE id=?").param(id).update();
        assertThat(files.candidates()).anyMatch(image -> image.id().equals(Long.toString(id)));
        assertThat(files.reclaim(id)).isTrue();
        assertThat(db.sql("SELECT id FROM file_resource WHERE id=?").param(id).query(Long.class).optional()).isEmpty();
        assertThatThrownBy(() -> storage.read(key)).isInstanceOf(java.nio.file.NoSuchFileException.class);
    }

    @Test
    void restrictsReviewAndStatisticsWhileAuthenticatedReadersCanSearch() throws Exception {
        var uploader = jwt().jwt(token -> token.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_UPLOADER"));
        mvc.perform(get("/api/reviews/pending").with(uploader)).andExpect(status().isForbidden());
        mvc.perform(get("/api/statistics").with(uploader)).andExpect(status().isForbidden());
        mvc.perform(get("/api/question-bank").param("keyword", "函数").with(uploader)).andExpect(status().isOk());
        mvc.perform(get("/api/statistics").with(jwt().jwt(token -> token.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))).andExpect(status().isOk());
    }

    @Test
    void scopesAreIndependentAndOnlyAdministratorsCanGrantThem() throws Exception {
        long upload = id("SELECT id FROM iam_role WHERE code='UPLOADER'");
        long review = id("SELECT id FROM iam_role WHERE code='REVIEWER'");
        String token = UUID.randomUUID().toString().substring(0, 8);
        var user = users.create(1, new IamDtos.CreateUser("scope" + token, "Scope IT", "DraftIT!Password32",
                List.of(upload, review)));
        var actor = users.create(1, new IamDtos.CreateUser("grant" + token, "Grant IT", "DraftIT!Password32",
                List.of(id("SELECT id FROM iam_role WHERE code='ADMIN'"))));
        long first = taxonomy.createSubject(id("SELECT id FROM education_stage WHERE code='JUNIOR'"),
                new Details("同名科目" + token, 0L), "J" + token).id();
        long second = taxonomy.createSubject(id("SELECT id FROM education_stage WHERE code='SENIOR'"),
                new Details("同名科目" + token, 0L), "G" + token).id();
        String path = "/api/users/" + user.id() + "/subject-scopes";
        var admin = jwt().jwt(t -> t.subject(actor.id().toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var ordinary = jwt().jwt(t -> t.subject(user.id().toString())).authorities(new SimpleGrantedAuthority("ROLE_UPLOADER"));
        var selection = new IamDtos.SubjectScopes(List.of(first), List.of(second));
        var body = json.writeValueAsString(selection);
        mvc.perform(put(path).with(ordinary).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(put(path).with(admin).contentType("application/json").content(body)).andExpect(status().isOk());
        mvc.perform(get(path).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.upload[0]").value((int) first))
                .andExpect(jsonPath("$.data.review[0]").value((int) second));
        mvc.perform(get("/api/auth/me/permissions").with(admin)).andExpect(jsonPath("$.data.admin").value(true))
                .andExpect(jsonPath("$.data.grants").isEmpty());
        mvc.perform(get("/api/auth/me/permissions").with(ordinary)).andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.grants.length()").value(2));
        assertThat(taxonomy.tree(null, null, true, user.id())).flatExtracting(node -> node.children())
                .extracting(node -> node.id()).containsExactlyInAnyOrder(first, second);
        assertThat(drafts.uploadSubjects(user.id(), false)).containsExactly(first);
        assertThat(drafts.uploadSubjects(actor.id(), true)).contains(first, second);
        users.replaceRoles(actor.id(), user.id(), List.of(review));
        users.replaceRoles(actor.id(), user.id(), List.of(review, upload));
        assertThat(scopes.get(user.id())).isEqualTo(new IamDtos.SubjectScopes(List.of(), List.of(second)));
        scopes.replace(actor.id(), user.id(), new IamDtos.SubjectScopes(List.of(), List.of()));
        assertThat(scopes.canReview(user.id())).isFalse();
        assertThat(taxonomy.tree(null, null, true, user.id())).isEmpty();
    }

    private long id(String sql) {
        return db.sql(sql).query(Long.class).single();
    }
}
