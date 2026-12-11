package com.questionbank.question;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("!test-offline")
class ReviewAccess {
    enum Scope {
        UNCONFIGURED, BANK_EXCEPT_OWN, BANK_INCLUDING_OWN
    }

    record Reviewer(long id, boolean excludesOwn) {}

    private final Scope scope;

    ReviewAccess(@Value("${question-bank.review.reviewer-scope:UNCONFIGURED}") Scope scope) {
        this.scope = scope;
    }

    boolean enabled(JwtAuthenticationToken actor) {
        return ImageController.hasRole(actor, "ADMIN")
                || (ImageController.hasRole(actor, "REVIEWER") && scope != Scope.UNCONFIGURED);
    }

    Reviewer reviewer(JwtAuthenticationToken actor) {
        if (!enabled(actor)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号未配置审核范围");
        return new Reviewer(Long.parseLong(actor.getName()),
                !ImageController.hasRole(actor, "ADMIN") && scope == Scope.BANK_EXCEPT_OWN);
    }
}
