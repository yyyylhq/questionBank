package com.questionbank.question;

import java.util.List;

import com.questionbank.common.ApiResponse;
import com.questionbank.user.service.SubjectScopeService;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test-offline")
@RequestMapping("/api")
class ReviewController {
    record Decision(String decision, String comment) {}

    private final Reviews reviews;

    private final ReviewAccess access;
    private final Drafts drafts;

    private final SubjectScopeService scopes;

    ReviewController(Reviews reviews, ReviewAccess access, Drafts drafts, SubjectScopeService scopes) {
        this.scopes = scopes;
        this.reviews = reviews;
        this.access = access;
        this.drafts = drafts;
    }

    @GetMapping("/reviews/access")
    ApiResponse<Boolean> access(JwtAuthenticationToken actor) {
        return ApiResponse.success(access.enabled(actor) && (ImageController.hasRole(actor, "ADMIN")
                || scopes.canReview(Long.parseLong(actor.getName()))));
    }

    @GetMapping("/reviews/pending")
    ApiResponse<List<Reviews.QueueItem>> pending(@RequestParam(required = false) Integer page, JwtAuthenticationToken actor) {
        return ApiResponse.success(reviews.pending(page, access.reviewer(actor)));
    }

    @GetMapping("/reviews/pending/{question}/{version}")
    ApiResponse<Drafts.ReviewDetail> detail(@PathVariable long question, @PathVariable long version, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.reviewDetail(question, version, access.reviewer(actor)));
    }

    @GetMapping("/reviews/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'REVIEWER')")
    ApiResponse<List<Reviews.HistoryItem>> recent(@RequestParam(defaultValue = "1") int page, JwtAuthenticationToken actor) {
        return ApiResponse.success(reviews.recent(Long.parseLong(actor.getName()), ImageController.hasRole(actor, "ADMIN"), page));
    }

    @PostMapping("/questions/{question}/versions/{version}/review")
    ApiResponse<Boolean> review(@PathVariable long question, @PathVariable long version,
                                @RequestBody Decision decision, JwtAuthenticationToken actor) {
        reviews.review(question, version, access.reviewer(actor), decision.decision(), decision.comment());
        return ApiResponse.success(true);
    }

    @GetMapping("/questions/{question}/reviews")
    @PreAuthorize("hasAnyRole('ADMIN', 'UPLOADER')")
    ApiResponse<List<Reviews.Record>> history(@PathVariable long question, JwtAuthenticationToken actor) {
        return ApiResponse.success(reviews.history(question, Long.parseLong(actor.getName()),
                ImageController.hasRole(actor, "ADMIN")));
    }
}
