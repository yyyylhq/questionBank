package com.questionbank.user.bootstrap;

import java.util.UUID;

import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.mapper.IamUserMapper;
import com.questionbank.user.service.IamUserService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminBootstrapMySqlIT {

    private static final String COUNT_ADMINS = """
            SELECT COUNT(*) FROM iam_user_role assignment
            JOIN iam_role role ON role.id = assignment.role_id
            WHERE role.code = 'ADMIN'
            """;

    @Test
    void bootstrapsInANonWebContextOnlyWhenThereIsNoAdmin() {
        try (var context = AdminBootstrapCommand.openContext()) {
            assertThat(context).isNotInstanceOf(WebServerApplicationContext.class);
            assertThat(context.getBean(Environment.class).getProperty("spring.sql.init.mode")).isEqualTo("never");
            var users = context.getBean(IamUserService.class);
            var mapper = context.getBean(IamUserMapper.class);
            var passwords = context.getBean(PasswordEncoder.class);
            assertThat(passwords).isInstanceOf(BCryptPasswordEncoder.class);
            var jdbc = new JdbcTemplate(context.getBean(javax.sql.DataSource.class));
            assertThat(jdbc.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.13");
            var transactions = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            var username = "iam-bootstrap-it-" + UUID.randomUUID();
            var second = username + "-2";
            var password = "Bootstrap-fixture-2026!";
            int existingAdmins = jdbc.queryForObject(COUNT_ADMINS, Integer.class);
            if (existingAdmins > 0) {
                assertThatThrownBy(() -> users.bootstrapAdmin(username, password))
                        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("An ADMIN user already exists");
                assertThat(users.findByUsername(username)).isNull();
                assertThat(jdbc.queryForObject(COUNT_ADMINS, Integer.class)).isEqualTo(existingAdmins);
                return;
            }
            transactions.executeWithoutResult(status -> {
                status.setRollbackOnly();
                long id = users.bootstrapAdmin(username, password);
                var admin = mapper.selectById(id);
                assertThat(admin.getUsername()).isEqualTo(username);
                assertThat(admin.getIsActive()).isTrue();
                assertThat(passwords.matches(password, admin.getPasswordHash())).isTrue();
                assertThat(users.getRoles(id)).extracting(IamDtos.RoleView::code).containsExactly("ADMIN");

                users.setStatus(id, id, false);
                assertThatThrownBy(() -> users.bootstrapAdmin(second, password))
                        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("An ADMIN user already exists");
                assertThat(users.findByUsername(second)).isNull();
            });
            assertThat(users.findByUsername(username)).isNull();
            assertThat(users.findByUsername(second)).isNull();
        }
    }
}
