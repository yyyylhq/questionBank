package com.questionbank.security;

import java.io.IOException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
public class JwtConfiguration {

    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties, ResourceLoader resources, Environment environment)
            throws IOException {
        if (environment.acceptsProfiles(Profiles.of("dev & prod"))) {
            throw new IllegalStateException("Activate either the dev or prod profile");
        }
        if (!StringUtils.hasText(properties.publicKey())) {
            if (environment.acceptsProfiles(Profiles.of("!dev")) || StringUtils.hasText(properties.privateKey())) {
                throw new IllegalStateException("Configure JWT_PUBLIC_KEY for JWT verification");
            }
            return token -> {
                throw new BadJwtException("JWT verification key is not configured");
            };
        }

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(readPublicKey(properties, resources)).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()),
                new JwtAudienceValidator(properties.audience()),
                new JwtTimestampValidator(Duration.ZERO),
                token -> token.getIssuedAt() != null && token.getExpiresAt() != null
                        && token.getExpiresAt().isAfter(token.getIssuedAt())
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid token lifetime", null))));
        return decoder;
    }

    @Bean
    @Conditional(PrivateKeyConfigured.class)
    JwtEncoder jwtEncoder(JwtProperties properties, ResourceLoader resources) throws IOException {
        try (var stream = resources.getResource(properties.privateKey()).getInputStream()) {
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(stream);
            RSAPublicKey publicKey = readPublicKey(properties, resources);
            if (!privateKey.getModulus().equals(publicKey.getModulus())) {
                throw new IllegalStateException("JWT_PUBLIC_KEY and JWT_PRIVATE_KEY must be a matching RSA pair");
            }
            return NimbusJwtEncoder.withKeyPair(publicKey, privateKey).build();
        }
    }

    static class PrivateKeyConfigured implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return StringUtils.hasText(context.getEnvironment().getProperty("question-bank.jwt.private-key"));
        }
    }

    private RSAPublicKey readPublicKey(JwtProperties properties, ResourceLoader resources) throws IOException {
        try (var stream = resources.getResource(properties.publicKey()).getInputStream()) {
            return RsaKeyConverters.x509().convert(stream);
        }
    }
}
