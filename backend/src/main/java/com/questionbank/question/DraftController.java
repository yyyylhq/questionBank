package com.questionbank.question;

import java.util.List;

import com.questionbank.common.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("!test-offline")
@PreAuthorize("hasAnyRole('ADMIN', 'UPLOADER')")
@RequestMapping("/api/questions")
class DraftController {
    private final Drafts drafts;

    DraftController(Drafts drafts) {
        this.drafts = drafts;
    }

    @GetMapping("/upload-subjects")
    ApiResponse<List<Long>> uploadSubjects(JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.uploadSubjects(user(actor), ImageController.hasRole(actor, "ADMIN")));
    }

    @GetMapping("/lookups")
    ApiResponse<Drafts.Lookups> lookups() {
        return ApiResponse.success(drafts.lookups());
    }

    @GetMapping
    ApiResponse<List<Drafts.Summary>> mine(@RequestParam(required = false) Integer page, @RequestParam(required = false) String status,
                                           JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.mine(user(actor), ImageController.hasRole(actor, "ADMIN"), page, status));
    }

    @PostMapping
    ApiResponse<Drafts.Draft> create(@RequestBody Drafts.Body body, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.create(user(actor), ImageController.hasRole(actor, "ADMIN"), body));
    }

    @GetMapping("/{question}/versions/{version}")
    ApiResponse<Drafts.Draft> read(@PathVariable long question, @PathVariable long version, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.read(question, version, user(actor), ImageController.hasRole(actor, "ADMIN")));
    }

    @PutMapping("/{question}/versions/{version}")
    ApiResponse<Drafts.Draft> update(@PathVariable long question, @PathVariable long version,
                                    @RequestBody Drafts.Body body, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.update(question, version, user(actor), ImageController.hasRole(actor, "ADMIN"), body));
    }

    record Copy(String sourceVersionId, boolean newQuestion) {}
    record Submit(String revision) {}

    @GetMapping("/{question}/versions")
    ApiResponse<List<Drafts.DraftVersion>> versions(@PathVariable long question, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.versions(question, user(actor), ImageController.hasRole(actor, "ADMIN")));
    }

    @PostMapping("/{question}/drafts")
    ApiResponse<Drafts.Draft> copy(@PathVariable long question, @RequestBody Copy copy, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.copy(question, QuestionDocument.id(copy.sourceVersionId()), user(actor),
                ImageController.hasRole(actor, "ADMIN"), copy.newQuestion()));
    }

    @PostMapping("/{question}/versions/{version}/submit")
    ApiResponse<Drafts.Draft> submit(@PathVariable long question, @PathVariable long version,
                                    @RequestBody Submit submit, JwtAuthenticationToken actor) {
        return ApiResponse.success(drafts.submit(question, version, user(actor),
                ImageController.hasRole(actor, "ADMIN"), submit.revision()));
    }

    private long user(JwtAuthenticationToken actor) {
        return Long.parseLong(actor.getName());
    }
}
