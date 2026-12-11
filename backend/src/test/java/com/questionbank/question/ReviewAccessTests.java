package com.questionbank.question;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewAccessTests {
    @Test
    void requiresExplicitReviewerScopeAndPreservesAdminSelfReview() {
        var reviewer = token("REVIEWER");
        var admin = token("ADMIN");
        var uploader = token("UPLOADER");
        var unset = new ReviewAccess(ReviewAccess.Scope.UNCONFIGURED);
        var exceptOwn = new ReviewAccess(ReviewAccess.Scope.BANK_EXCEPT_OWN);
        var all = new ReviewAccess(ReviewAccess.Scope.BANK_INCLUDING_OWN);

        assertThat(unset.enabled(reviewer)).isFalse();
        assertThat(exceptOwn.reviewer(reviewer).excludesOwn()).isTrue();
        assertThat(all.reviewer(reviewer).excludesOwn()).isFalse();
        assertThat(exceptOwn.reviewer(admin).excludesOwn()).isFalse();
        assertThat(all.enabled(uploader)).isFalse();
    }

    private JwtAuthenticationToken token(String role) {
        return new JwtAuthenticationToken(Jwt.withTokenValue("test").header("alg", "RS256").subject("42").build(),
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
