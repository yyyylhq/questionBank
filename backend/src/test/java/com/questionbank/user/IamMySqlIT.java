package com.questionbank.user;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.questionbank.security.CanReviewQuestions;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.entity.IamRole;
import com.questionbank.user.entity.IamUser;
import com.questionbank.user.entity.IamUserRole;
import com.questionbank.user.mapper.IamRoleMapper;
import com.questionbank.user.mapper.IamUserMapper;
import com.questionbank.user.mapper.IamUserRoleMapper;
import com.questionbank.user.service.IamUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
@Import({IamMySqlIT.ReviewPermissionProbe.class, IamMySqlIT.FailureInjection.class})
class IamMySqlIT {

    private static final String PASSWORD = "Fixture-password-42";
    private static final String ISSUER = "iam-integration";
    private static final String AUDIENCE = "iam-integration-api";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired IamUserService users;
    @Autowired IamUserMapper userMapper;
    @Autowired IamRoleMapper roleMapper;
    @Autowired IamUserRoleMapper linkMapper;
    @Autowired JwtEncoder encoder;
    @Autowired JwtDecoder decoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired RoleInsertFailure roleInsertFailure;

    private long adminId;
    private long uploaderId;
    private long reviewerId;
    private long adminRole;
    private long uploaderRole;
    private long reviewerRole;
    private String adminName;
    private String uploaderName;
    private String reviewerName;

    @DynamicPropertySource
    static void jwtKeys(DynamicPropertyRegistry registry) throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var pair = generator.generateKeyPair();
        var directory = Files.createTempDirectory("qb-iam-it-");
        directory.toFile().deleteOnExit();
        var publicPath = directory.resolve("public.pem");
        var privatePath = directory.resolve("private.pem");
        publicPath.toFile().deleteOnExit();
        privatePath.toFile().deleteOnExit();
        var base64 = Base64.getMimeEncoder(64, new byte[]{'\n'});
        Files.writeString(publicPath, "-----BEGIN PUBLIC KEY-----\n"
                + base64.encodeToString(pair.getPublic().getEncoded()) + "\n-----END PUBLIC KEY-----\n",
                StandardCharsets.US_ASCII);
        Files.writeString(privatePath, "-----BEGIN PRIVATE KEY-----\n"
                + base64.encodeToString(pair.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n",
                StandardCharsets.US_ASCII);
        registry.add("question-bank.jwt.public-key", () -> publicPath.toUri().toString());
        registry.add("question-bank.jwt.private-key", () -> privatePath.toUri().toString());
        registry.add("question-bank.jwt.issuer", () -> ISSUER);
        registry.add("question-bank.jwt.audience", () -> AUDIENCE);
    }

    @BeforeEach
    void createRollbackOnlyFixtures() {
        adminRole = roleId("ADMIN");
        uploaderRole = roleId("UPLOADER");
        reviewerRole = roleId("REVIEWER");
        adminName = fixtureName();
        uploaderName = fixtureName();
        reviewerName = fixtureName();
        adminId = users.create(1, new IamDtos.CreateUser(adminName, "Admin fixture", PASSWORD,
                List.of(adminRole, uploaderRole))).id();
        uploaderId = users.create(1, new IamDtos.CreateUser(uploaderName, "Uploader fixture", PASSWORD,
                List.of(uploaderRole))).id();
        reviewerId = users.create(1, new IamDtos.CreateUser(reviewerName, "Reviewer fixture", PASSWORD,
                List.of(reviewerRole))).id();
    }

    @Test
    void authenticatesSignsAndReturnsMultipleRolesWithoutPasswordHash() throws Exception {
        var token = login(adminName, PASSWORD);
        var jwt = decoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo(Long.toString(adminId));
        assertThat(jwt.getHeaders()).containsEntry("alg", "RS256");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactlyInAnyOrder("ADMIN", "UPLOADER");
        assertThat(jwt.getAudience()).containsExactly(AUDIENCE);
        assertThat(jwt.getIssuedAt()).isBefore(jwt.getExpiresAt());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(adminId))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.roles.length()").value(2));
        mvc.perform(get("/api/users/{id}", adminId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        assertThat(passwords.matches(PASSWORD, userMapper.selectById(adminId).getPasswordHash())).isTrue();
    }

    @Test
    void rejectsWrongPasswordAndDisabledAccountIncludingAnExistingToken() throws Exception {
        var token = login(uploaderName, PASSWORD);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", uploaderName, "password", "not-the-password"))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("HTTP_401"));
        var admin = bearer(login(adminName, PASSWORD));
        mvc.perform(patch("/api/users/{id}/status", uploaderId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", uploaderName, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/users/{id}/status", uploaderId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(true));
    }

    @Test
    void enforcesAdminOnlyEndpointsAndIgnoresStaleRoleClaims() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users").header("Authorization", bearer(login(adminName, PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].passwordHash").doesNotExist());
        mvc.perform(get("/api/users").header("Authorization", bearer(login(uploaderName, PASSWORD))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", bearer(login(reviewerName, PASSWORD))))
                .andExpect(status().isForbidden());
        var stale = sign(uploaderId, ISSUER, AUDIENCE, Instant.now().plusSeconds(60));
        mvc.perform(put("/api/users/{id}/roles", uploaderId).header("Authorization", bearer(stale))
                .contentType(MediaType.APPLICATION_JSON).content("{\"roleIds\":[" + adminRole + "]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsExpiredWrongIssuerAndWrongAudienceTokens() throws Exception {
        var future = Instant.now().plusSeconds(60);
        for (String token : List.of(
                sign(adminId, ISSUER, AUDIENCE, Instant.now().minusSeconds(10)),
                sign(adminId, "wrong-issuer", AUDIENCE, future),
                sign(adminId, ISSUER, "wrong-audience", future))) {
            mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void deduplicatesRoleAssignmentsAndValidatesRoleIds() throws Exception {
        var authorization = bearer(login(adminName, PASSWORD));
        String body = json.writeValueAsString(Map.of("roleIds", List.of(uploaderRole, uploaderRole, reviewerRole)));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put("/api/users/{id}/roles", uploaderId).header("Authorization", authorization)
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
        }
        assertThat(linkMapper.selectCount(Wrappers.<IamUserRole>lambdaQuery()
                .eq(IamUserRole::getUserId, uploaderId))).isEqualTo(2);
        mvc.perform(get("/api/users/{id}/roles", uploaderId).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get("/api/roles").header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(3));
        mvc.perform(put("/api/users/{id}/roles", uploaderId).header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content("{\"roleIds\":[9223372036854775807]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void replacesAdminAndUploaderWithUploaderThenReviewerAndRollsBackFailedReplacement() throws Exception {
        var authorization = bearer(login(adminName, PASSWORD));
        long target = users.create(adminId, new IamDtos.CreateUser(fixtureName(), "Replace roles fixture", PASSWORD,
                List.of(adminRole, uploaderRole))).id();
        assertThat(storedRoleIds(target)).containsExactlyInAnyOrder(adminRole, uploaderRole);

        for (long desiredRole : List.of(uploaderRole, reviewerRole)) {
            mvc.perform(put("/api/users/{id}/roles", target).header("Authorization", authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("roleIds", List.of(desiredRole)))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(desiredRole));
            assertThat(storedRoleIds(target)).containsExactly(desiredRole);
            assertOtherRolesUnchanged();
        }

        var failedReplacement = new TransactionTemplate(transactions);
        failedReplacement.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        roleInsertFailure.beforeInsert.set(() -> assertThat(storedRoleIds(target)).isEmpty());
        try {
            assertThatThrownBy(() -> failedReplacement.executeWithoutResult(
                    status -> users.replaceRoles(adminId, target, List.of(uploaderRole))))
                    .hasRootCauseMessage("Simulated role insert failure");
        } finally {
            roleInsertFailure.beforeInsert.remove();
        }
        assertThat(storedRoleIds(target)).containsExactly(reviewerRole);
        assertOtherRolesUnchanged();
    }

    private List<Long> storedRoleIds(long userId) {
        return jdbc.queryForList("SELECT role_id FROM iam_user_role WHERE user_id = ?", Long.class, userId);
    }

    private void assertOtherRolesUnchanged() {
        assertThat(storedRoleIds(adminId)).containsExactlyInAnyOrder(adminRole, uploaderRole);
        assertThat(storedRoleIds(uploaderId)).containsExactly(uploaderRole);
        assertThat(storedRoleIds(reviewerId)).containsExactly(reviewerRole);
    }

    @Test
    void createsUpdatesAndChangesPasswordWithCurrentCredentials() throws Exception {
        var admin = bearer(login(adminName, PASSWORD));
        var fixture = fixtureName();
        var request = Map.of("username", fixture, "displayName", "New fixture",
                "password", PASSWORD, "roleIds", List.of(uploaderRole));
        mvc.perform(post("/api/users").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        long target = userMapper.selectOne(Wrappers.<IamUser>lambdaQuery().eq(IamUser::getUsername, fixture)).getId();
        var renamed = fixtureName();
        mvc.perform(put("/api/users/{id}", target).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", renamed, "displayName", "Updated fixture"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value(renamed));
        var token = bearer(login(renamed, PASSWORD));
        var newPassword = "Changed-fixture-password-99";
        mvc.perform(post("/api/auth/change-password").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("currentPassword", "wrong", "newPassword", newPassword))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/change-password").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("currentPassword", PASSWORD, "newPassword", newPassword))))
                .andExpect(status().isOk());
        assertThat(login(renamed, newPassword)).isNotBlank();
    }

    @Test
    void grantsReviewCapabilityToAdminEvenWithUploaderRoleAndToReviewer() throws Exception {
        mvc.perform(get("/test/iam/review").param("uploadedBy", Long.toString(adminId))
                .header("Authorization", bearer(login(adminName, PASSWORD))))
                .andExpect(status().isOk());
        mvc.perform(get("/test/iam/review").param("uploadedBy", Long.toString(adminId))
                .header("Authorization", bearer(login(reviewerName, PASSWORD))))
                .andExpect(status().isOk());
        mvc.perform(get("/test/iam/review").param("uploadedBy", Long.toString(uploaderId))
                .header("Authorization", bearer(login(uploaderName, PASSWORD))))
                .andExpect(status().isForbidden());
    }

    private String login(String username, String password) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.profile.user.passwordHash").doesNotExist())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).at("/data/accessToken").asString();
    }

    private long roleId(String code) {
        return roleMapper.selectOne(Wrappers.<IamRole>lambdaQuery().eq(IamRole::getCode, code)).getId();
    }

    private String sign(long id, String issuer, String audience, Instant expiry) {
        var claims = JwtClaimsSet.builder().subject(Long.toString(id)).issuer(issuer).audience(List.of(audience))
                .issuedAt(Instant.now().minusSeconds(60)).expiresAt(expiry).claim("roles", List.of("ADMIN")).build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String fixtureName() {
        return "iam-it-" + UUID.randomUUID();
    }

    @TestComponent
    @RestController
    static class ReviewPermissionProbe {

        @CanReviewQuestions
        @GetMapping("/test/iam/review")
        public String review(@RequestParam long uploadedBy) {
            return "allowed:" + uploadedBy;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FailureInjection {

        @Bean
        RoleInsertFailure roleInsertFailure() {
            return new RoleInsertFailure();
        }
    }

    @Intercepts(@Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}))
    static class RoleInsertFailure implements Interceptor {

        private final ThreadLocal<Runnable> beforeInsert = new ThreadLocal<>();

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            var probe = beforeInsert.get();
            var statement = (MappedStatement) invocation.getArgs()[0];
            if (probe != null && statement.getId().equals(IamUserRoleMapper.class.getName() + ".insert")) {
                beforeInsert.remove();
                probe.run();
                throw new IllegalStateException("Simulated role insert failure");
            }
            return invocation.proceed();
        }
    }
}
