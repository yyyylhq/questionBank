package com.questionbank.security;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigurationTests {

    @TempDir
    Path directory;

    JwtDecoder decoder;
    JwtEncoder encoder;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var keyPair = generator.generateKeyPair();
        var publicKey = writePem("public.pem", "PUBLIC KEY", keyPair.getPublic().getEncoded());
        var privateKey = writePem("private.pem", "PRIVATE KEY", keyPair.getPrivate().getEncoded());
        var properties = new JwtProperties("question-bank", "question-bank-api", publicKey, privateKey);
        var resources = new DefaultResourceLoader();
        var configuration = new JwtConfiguration();
        decoder = configuration.jwtDecoder(properties, resources, new StandardEnvironment());
        encoder = configuration.jwtEncoder(properties, resources);
    }

    @Test
    void signsAndVerifiesWithExternalRsaKeys() {
        assertThat(decoder.decode(sign("question-bank", "question-bank-api")).getSubject()).isEqualTo("user-1");
    }

    @Test
    void rejectsUnexpectedIssuerAndAudience() {
        assertThatThrownBy(() -> decoder.decode(sign("other-issuer", "question-bank-api")))
                .isInstanceOf(JwtValidationException.class);
        assertThatThrownBy(() -> decoder.decode(sign("question-bank", "other-audience")))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void rejectsExpiredTokenWithoutExpiryGracePeriod() {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer("question-bank")
                .subject("42")
                .audience(List.of("question-bank-api"))
                .issuedAt(now.minusSeconds(60))
                .expiresAt(now.minusSeconds(1))
                .build();
        var token = encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtValidationException.class);
    }

    private String sign(String issuer, String audience) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("user-1")
                .audience(List.of(audience))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private String writePem(String fileName, String label, byte[] key) throws Exception {
        var target = directory.resolve(fileName);
        var payload = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(key);
        Files.writeString(target, "-----BEGIN " + label + "-----\n" + payload
                + "\n-----END " + label + "-----\n", StandardCharsets.US_ASCII);
        return target.toUri().toString();
    }
}
