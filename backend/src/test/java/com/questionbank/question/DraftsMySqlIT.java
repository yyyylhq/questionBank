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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class DraftsMySqlIT {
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
    void createsAndUpdatesDraftWithImageReferences() {
        var token = UUID.randomUUID().toString().substring(0, 8);
        var actor = users.create(1, new IamDtos.CreateUser("draftit" + token, "Draft IT", "DraftIT!Password32", List.of()));
        long user = Long.parseLong(actor.id().toString());
        long stage = id("SELECT id FROM education_stage WHERE code='SENIOR'");
        long subject = db.sql("SELECT id FROM subject WHERE stage_id=? AND code='A'").param(stage).query(Long.class)
                .optional().orElseGet(() -> taxonomy.createSubject(stage, new Details("语文", 0L)).id());
        var section = taxonomy.createChild(TaxonomyLevel.SECTION, subject, new Details("IT section " + token, 0L));
        var point = taxonomy.createChild(TaxonomyLevel.POINT, section.id(), new Details("IT point " + token, 0L));
        var category = taxonomy.createChild(TaxonomyLevel.CATEGORY, point.id(), new Details("IT category " + token, 0L));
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
        var draft = drafts.create(user, new Drafts.Body(Long.toString(category.id()), List.of(), Long.toString(grade),
                Long.toString(type), null, null, new BigDecimal("0.500"), text, null, null, List.of(), null));
        assertThat(db.sql("SELECT COUNT(*) FROM question_version_resource WHERE question_version_id=?")
                .param(Long.valueOf(draft.versionId())).query(Integer.class).single()).isEqualTo(1);
        assertThat(drafts.mine(user, 1, null)).hasSize(1);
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
        assertThat(drafts.submit(question, version, user, false, ready.body().revision()).status()).isEqualTo("PENDING");
        var newer = drafts.copy(question, version, user, false, false);
        assertThat(newer.versionNo()).isEqualTo(2);
        assertThatThrownBy(() -> drafts.submit(question, Long.parseLong(newer.versionId()), user, false, newer.body().revision()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        reviews.review(question, version, new ReviewAccess.Reviewer(user, false), "APPROVED", "集成测试");
        assertThat(drafts.versions(question, user, false)).satisfiesExactly(
                item -> { assertThat(item.latest()).isTrue(); assertThat(item.current()).isFalse(); },
                item -> { assertThat(item.latest()).isFalse(); assertThat(item.current()).isTrue(); });
        assertThat(reviews.history(question, user, false)).singleElement().satisfies(
                item -> assertThat(item.decision()).isEqualTo("APPROVED"));
        assertThat(bank.published(question).versionNo()).isEqualTo(1);
        var filter = new QuestionBank.Filter("稿", stage, subject, grade, section.id(), point.id(), category.id(), null,
                null, null, new BigDecimal("0.4"), new BigDecimal("0.6"), type, 1);
        assertThat(bank.search(filter).entries()).singleElement().satisfies(
                hit -> assertThat(hit.id()).isEqualTo(draft.questionId()));
        assertThat(statistics.statistics().published()).isPositive();
        assertThat(files.read(image, user + 1, false, null).bytes()).containsExactly(png);
        assertThat(files.reclaim(image)).isFalse();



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

    private long id(String sql) {
        return db.sql(sql).query(Long.class).single();
    }
}
