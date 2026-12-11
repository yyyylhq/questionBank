package com.questionbank.user.controller;

import com.questionbank.common.ApiResponse;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.service.IamAuthenticationService;
import com.questionbank.user.service.IamUserService;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test-offline")
@RequestMapping("/api/auth")
public class AuthController {

    private final IamAuthenticationService authentication;
    private final IamUserService users;

    public AuthController(IamAuthenticationService authentication, IamUserService users) {
        this.authentication = authentication;
        this.users = users;
    }

    @PostMapping("/login")
    public ApiResponse<IamDtos.LoginResult> login(@Valid @RequestBody IamDtos.Login request) {
        return ApiResponse.success(authentication.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<IamDtos.Profile> me(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(users.activeProfile(Long.parseLong(jwt.getSubject())));
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody IamDtos.ChangePassword request) {
        users.changePassword(Long.parseLong(jwt.getSubject()), request);
        return ApiResponse.success(null);
    }
}
