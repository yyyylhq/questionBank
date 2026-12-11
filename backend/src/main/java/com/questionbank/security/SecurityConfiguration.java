package com.questionbank.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.questionbank.common.ApiResponse;
import com.questionbank.user.service.IamAuthenticationService;
import com.questionbank.user.service.IamUserService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, JsonMapper jsonMapper,
                                            ObjectProvider<IamUserService> users)
            throws Exception {
        var entryPoint = new BearerTokenAuthenticationEntryPoint();
        var accessDenied = new BearerTokenAccessDeniedHandler();
        AuthenticationEntryPoint unauthorized = (request, response, exception) -> {
            entryPoint.commence(request, response, exception);
            writeError(response, jsonMapper, "HTTP_401", "Unauthorized");
        };
        AccessDeniedHandler forbidden = (request, response, exception) -> {
            accessDenied.handle(request, response, exception);
            writeError(response, jsonMapper, "HTTP_403", "Forbidden");
        };
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll();
                    authorize.requestMatchers("/api/users", "/api/users/**", "/api/roles").hasRole("ADMIN");
                    if (environment.acceptsProfiles(Profiles.of("dev & !prod"))) {
                        authorize.requestMatchers("/v3/api-docs", "/v3/api-docs/**",
                                "/v3/api-docs.yaml", "/swagger-ui.html", "/swagger-ui/**").permitAll();
                    }
                    authorize.anyRequest().authenticated();
                })
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                            var iam = users.getIfAvailable();
                            if (iam == null) {
                                throw new BadCredentialsException("Account lookup is unavailable");
                            }
                            long userId = userId(token.getSubject());
                            var profile = iam.activeProfile(userId);
                            return new JwtAuthenticationToken(token, IamAuthenticationService.authorities(profile.roles()));
                        }))
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .build();
    }

    private long userId(String subject) {
        try {
            long id = Long.parseLong(subject);
            if (id > 0 && Long.toString(id).equals(subject)) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // Invalid or missing subject.
        }
        throw new BadCredentialsException("Invalid token subject");
    }

    private void writeError(HttpServletResponse response, JsonMapper mapper, String code, String message)
            throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        mapper.writeValue(response.getOutputStream(), ApiResponse.error(code, message));
    }
}
