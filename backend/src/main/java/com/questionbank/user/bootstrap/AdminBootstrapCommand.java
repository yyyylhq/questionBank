package com.questionbank.user.bootstrap;

import com.questionbank.config.MyBatisConfiguration;
import com.questionbank.security.PasswordAuthenticationConfiguration;
import com.questionbank.user.service.IamUserService;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

public final class AdminBootstrapCommand {

    private AdminBootstrapCommand() {
    }

    public static int run(String[] args) {
        if (args.length != 1 || !"--bootstrap-admin".equals(args[0])) {
            System.err.println("Use --bootstrap-admin alone. Supply credentials through environment variables.");
            return 2;
        }
        String username = System.getenv("IAM_BOOTSTRAP_USERNAME");
        String password = System.getenv("IAM_BOOTSTRAP_PASSWORD");
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            System.err.println("Set IAM_BOOTSTRAP_USERNAME and IAM_BOOTSTRAP_PASSWORD.");
            return 2;
        }

        try (var context = openContext()) {
            long id = context.getBean(IamUserService.class).bootstrapAdmin(username, password);
            System.out.println("Initial administrator created. User ID: " + id);
            return 0;
        } catch (ResponseStatusException exception) {
            System.err.println(exception.getReason());
            return 1;
        } catch (RuntimeException exception) {
            System.err.println("Administrator initialization failed.");
            return 1;
        }
    }

    static ConfigurableApplicationContext openContext() {
        return new SpringApplicationBuilder(BootstrapSources.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .run("--spring.main.web-application-type=none", "--spring.sql.init.mode=never",
                        "--mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl");
    }

    // Explicit sources keep the HTTP application and JWT configuration out of this process.
    @EnableAutoConfiguration
    @Import({MyBatisConfiguration.class, PasswordAuthenticationConfiguration.class, IamUserService.class})
    static class BootstrapSources {
    }
}
