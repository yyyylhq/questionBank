package com.questionbank.taxonomy.controller;

import java.util.List;

import com.questionbank.common.ApiResponse;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Details;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Node;
import com.questionbank.taxonomy.dto.TaxonomyDtos.SectionPage;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Status;
import com.questionbank.taxonomy.dto.TaxonomyDtos.SubjectDetails;
import com.questionbank.taxonomy.dto.TaxonomyDtos.TreeNode;
import com.questionbank.taxonomy.mapper.TaxonomyLevel;
import com.questionbank.taxonomy.service.TaxonomyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test-offline")
@RequestMapping("/api/taxonomy")
@PreAuthorize("hasAnyRole('ADMIN', 'UPLOADER', 'REVIEWER')")
public class TaxonomyController {

    private final TaxonomyService taxonomy;

    public TaxonomyController(TaxonomyService taxonomy) {
        this.taxonomy = taxonomy;
    }

    @GetMapping("/stages")
    public ApiResponse<List<Node>> stages(Authentication authentication,
                                         @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.stages(visibleStatus(authentication, active), viewer(authentication)));
    }

    @GetMapping("/stages/{stageId}/subjects")
    public ApiResponse<List<Node>> subjects(Authentication authentication, @PathVariable @Positive long stageId,
                                           @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.children(TaxonomyLevel.SUBJECT, stageId, visibleStatus(authentication, active), viewer(authentication)));
    }

    @GetMapping("/sections")
    public ApiResponse<SectionPage> sections(Authentication authentication,
                                             @RequestParam(required = false) @Positive Long subjectId,
                                             @RequestParam(required = false) Boolean active,
                                             @RequestParam(defaultValue = "1") @Min(1) @Max(Integer.MAX_VALUE) long page,
                                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.success(taxonomy.sections(subjectId, visibleStatus(authentication, active), page, size, viewer(authentication)));
    }

    @GetMapping("/subjects/{subjectId}/sections")
    public ApiResponse<List<Node>> sectionsBySubject(Authentication authentication, @PathVariable @Positive long subjectId,
                                                     @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.children(TaxonomyLevel.SECTION, subjectId, visibleStatus(authentication, active), viewer(authentication)));
    }

    @GetMapping("/sections/{sectionId}/points")
    public ApiResponse<List<Node>> points(Authentication authentication, @PathVariable @Positive long sectionId,
                                         @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.children(TaxonomyLevel.POINT, sectionId, visibleStatus(authentication, active), viewer(authentication)));
    }

    @GetMapping("/points/{pointId}/categories")
    public ApiResponse<List<Node>> categories(Authentication authentication, @PathVariable @Positive long pointId,
                                              @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.children(TaxonomyLevel.CATEGORY, pointId, visibleStatus(authentication, active), viewer(authentication)));
    }

    @GetMapping("/tree")
    public ApiResponse<List<TreeNode>> tree(Authentication authentication,
                                          @RequestParam(required = false) @Positive Long stageId,
                                          @RequestParam(required = false) @Positive Long subjectId,
                                          @RequestParam(required = false) Boolean active) {
        return ApiResponse.success(taxonomy.tree(stageId, subjectId, visibleStatus(authentication, active), viewer(authentication)));
    }

    @PostMapping("/stages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> createStage(@Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.createStage(details));
    }

    @PostMapping("/stages/{stageId}/subjects")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> createSubject(@PathVariable @Positive long stageId, @Valid @RequestBody SubjectDetails details) {
        return ApiResponse.success(taxonomy.createSubject(stageId, new Details(details.name(), details.sortOrder()), details.code()));
    }

    @DeleteMapping("/stages/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deleteStage(@PathVariable @Positive long id) {
        taxonomy.deleteEmpty(TaxonomyLevel.STAGE, id);
        return ApiResponse.success(null);
    }

    @DeleteMapping("/subjects/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deleteSubject(@PathVariable @Positive long id) {
        taxonomy.deleteEmpty(TaxonomyLevel.SUBJECT, id);
        return ApiResponse.success(null);
    }

    @DeleteMapping("/sections/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deleteSection(@PathVariable @Positive long id) {
        taxonomy.deleteEmpty(TaxonomyLevel.SECTION, id);
        return ApiResponse.success(null);
    }

    @PostMapping("/subjects/{subjectId}/sections")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Node> createSection(Authentication authentication, @PathVariable @Positive long subjectId, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.createChild(TaxonomyLevel.SECTION, subjectId, details, viewer(authentication)));
    }

    @PostMapping("/sections/{sectionId}/points")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Node> createPoint(Authentication authentication, @PathVariable @Positive long sectionId, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.createChild(TaxonomyLevel.POINT, sectionId, details, viewer(authentication)));
    }

    @PostMapping("/points/{pointId}/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Node> createCategory(Authentication authentication, @PathVariable @Positive long pointId, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.createChild(TaxonomyLevel.CATEGORY, pointId, details, viewer(authentication)));
    }

    @PutMapping("/sections/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> updateSection(@PathVariable @Positive long id, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.update(TaxonomyLevel.SECTION, id, details));
    }

    @PutMapping("/points/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> updatePoint(@PathVariable @Positive long id, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.update(TaxonomyLevel.POINT, id, details));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> updateCategory(@PathVariable @Positive long id, @Valid @RequestBody Details details) {
        return ApiResponse.success(taxonomy.update(TaxonomyLevel.CATEGORY, id, details));
    }

    @PatchMapping("/sections/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> sectionStatus(@PathVariable @Positive long id, @Valid @RequestBody Status status) {
        return ApiResponse.success(taxonomy.setStatus(TaxonomyLevel.SECTION, id, status.active()));
    }

    @PatchMapping("/points/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> pointStatus(@PathVariable @Positive long id, @Valid @RequestBody Status status) {
        return ApiResponse.success(taxonomy.setStatus(TaxonomyLevel.POINT, id, status.active()));
    }

    @PatchMapping("/categories/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Node> categoryStatus(@PathVariable @Positive long id, @Valid @RequestBody Status status) {
        return ApiResponse.success(taxonomy.setStatus(TaxonomyLevel.CATEGORY, id, status.active()));
    }

    // Only administrators bypass subject filtering. The caller cannot supply this ID.
    private static Long viewer(Authentication authentication) {
        return authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))
                ? null : Long.valueOf(authentication.getName());
    }

    private static Boolean visibleStatus(Authentication authentication, Boolean requested) {
        if (viewer(authentication) == null) {
            return requested;
        }
        if (Boolean.FALSE.equals(requested)) {
            throw new AccessDeniedException("Only administrators can query inactive classifications");
        }
        return true;
    }
}
