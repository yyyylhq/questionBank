package com.questionbank.question;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("!test-offline")
public class ReviewAccess {
    enum Scope {
        UNCONFIGURED, BANK_EXCEPT_OWN, BANK_INCLUDING_OWN
    }

    record Reviewer(long id, boolean excludesOwn, boolean admin) {}

    // Queries using this condition bind the administrator flag and reviewer ID, in that order.
    static final String SUBJECT_ALLOWED = """
            (? OR EXISTS (
                SELECT 1 FROM iam_user_subject_scope g
                JOIN iam_user_role ur ON ur.id=g.user_role_id JOIN iam_role role_row ON role_row.id=ur.role_id
                JOIN subject s ON s.id=g.subject_id JOIN education_stage e ON e.id=s.stage_id
                WHERE ur.user_id=? AND role_row.code='REVIEWER' AND g.subject_id=v.subject_id
                    AND s.stage_id=v.stage_id AND s.is_active=1 AND e.is_active=1
            ))
            """;

    private final Scope scope;

    ReviewAccess(@Value("${question-bank.review.reviewer-scope:UNCONFIGURED}") Scope scope) {
        this.scope = scope;
    }

    public boolean enabled(JwtAuthenticationToken actor) {
        return ImageController.hasRole(actor, "ADMIN")
                || (ImageController.hasRole(actor, "REVIEWER") && scope != Scope.UNCONFIGURED);
    }

    public boolean excludesOwn(JwtAuthenticationToken actor) {
        return !ImageController.hasRole(actor, "ADMIN") && scope == Scope.BANK_EXCEPT_OWN;
    }

    Reviewer reviewer(JwtAuthenticationToken actor) {
        if (!enabled(actor)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号未配置审核范围");
        return new Reviewer(Long.parseLong(actor.getName()),
                excludesOwn(actor),
                ImageController.hasRole(actor, "ADMIN"));
    }
}
