package com.questionbank.user.controller;

import java.util.List;

import com.questionbank.common.ApiResponse;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.service.IamUserService;
import com.questionbank.user.service.SubjectScopeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
@RequestMapping("/api")
@PreAuthorize("hasRole('ADMIN')")
public class IamAdminController {

    private final IamUserService users;

    private final SubjectScopeService scopes;

    public IamAdminController(IamUserService users, SubjectScopeService scopes) {
        this.scopes = scopes;
        this.users = users;
    }

    @GetMapping("/users")
    public ApiResponse<IamDtos.UserPage> list(@RequestParam(defaultValue = "1") @Min(1) @Max(Integer.MAX_VALUE) long page,
                                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.success(users.list(page, size));
    }

    @GetMapping("/users/{id}")
    public ApiResponse<IamDtos.UserView> get(@PathVariable @Positive long id) {
        return ApiResponse.success(users.get(id));
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<IamDtos.UserView> create(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody IamDtos.CreateUser request) {
        return ApiResponse.success(users.create(Long.parseLong(jwt.getSubject()), request));
    }

    @PutMapping("/users/{id}")
    public ApiResponse<IamDtos.UserView> update(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable @Positive long id,
                                                @Valid @RequestBody IamDtos.UpdateUser request) {
        return ApiResponse.success(users.update(Long.parseLong(jwt.getSubject()), id, request));
    }

    @PatchMapping("/users/{id}/status")
    public ApiResponse<IamDtos.UserView> status(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable @Positive long id,
                                                @Valid @RequestBody IamDtos.ChangeStatus request) {
        return ApiResponse.success(users.setStatus(Long.parseLong(jwt.getSubject()), id, request.active()));
    }

    @GetMapping("/users/{id}/roles")
    public ApiResponse<List<IamDtos.RoleView>> roles(@PathVariable @Positive long id) {
        return ApiResponse.success(users.getRoles(id));
    }

    @PutMapping("/users/{id}/roles")
    public ApiResponse<List<IamDtos.RoleView>> replaceRoles(@AuthenticationPrincipal Jwt jwt,
                                                            @PathVariable @Positive long id,
                                                            @Valid @RequestBody IamDtos.ReplaceRoles request) {
        return ApiResponse.success(users.replaceRoles(Long.parseLong(jwt.getSubject()), id, request.roleIds()));
    }

    @GetMapping("/users/{id}/subject-scopes")
    public ApiResponse<IamDtos.SubjectScopes> scopes(@PathVariable @Positive long id) {
        users.get(id);
        return ApiResponse.success(scopes.get(id));
    }

    @PutMapping("/users/{id}/subject-scopes")
    public ApiResponse<IamDtos.SubjectScopes> replaceScopes(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive long id, @Valid @RequestBody IamDtos.SubjectScopes request) {
        return ApiResponse.success(scopes.replace(Long.parseLong(jwt.getSubject()), id, request));
    }

    @GetMapping("/roles")
    public ApiResponse<List<IamDtos.RoleView>> roleCatalog() {
        return ApiResponse.success(users.listRoles());
    }
}
