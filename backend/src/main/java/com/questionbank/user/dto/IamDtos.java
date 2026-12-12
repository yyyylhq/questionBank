package com.questionbank.user.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.questionbank.user.entity.IamRole;
import com.questionbank.user.entity.IamUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class IamDtos {

    private IamDtos() {
    }

    public record Login(@NotBlank @Size(max = 64) String username,
                        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotBlank @Size(max = 72) String password) {
    }

    public record CreateUser(@NotBlank @Size(max = 64) String username,
                             @NotBlank @Size(max = 100) String displayName,
                             @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotBlank @Size(max = 72) String password,
                             @NotNull @Size(max = 100) List<@NotNull @Positive Long> roleIds) {
    }

    public record UpdateUser(@NotBlank @Size(max = 64) String username,
                             @NotBlank @Size(max = 100) String displayName) {
    }

    public record ChangeStatus(@NotNull Boolean active) {
    }

    public record SubjectGrant(String role, String stage, String subject) {}

    public record MyPermissions(boolean admin, boolean reviewEnabled, boolean excludesOwn,
                                List<SubjectGrant> grants) {}

    public record SubjectScopes(
            @NotNull List<@NotNull @Positive Long> upload,
            @NotNull List<@NotNull @Positive Long> review) {
    }

    public record ReplaceRoles(@NotNull @Size(max = 100) List<@NotNull @Positive Long> roleIds) {
    }

    public record ChangePassword(
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotBlank @Size(max = 72) String currentPassword,
            @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotBlank @Size(max = 72) String newPassword) {
    }

    public record UserView(Long id, String username, String displayName, boolean active,
                           LocalDateTime createdAt, LocalDateTime updatedAt) {
        public static UserView from(IamUser user) {
            return new UserView(user.getId(), user.getUsername(), user.getDisplayName(), user.getIsActive(),
                    user.getCreatedAt(), user.getUpdatedAt());
        }
    }

    public record RoleView(Long id, String code, String name) {
        public static RoleView from(IamRole role) {
            return new RoleView(role.getId(), role.getCode(), role.getName());
        }
    }

    public record UserPage(List<UserView> records, long page, long size, long total) {
    }

    public record Profile(UserView user, List<RoleView> roles) {
    }

    public record LoginResult(String accessToken, String tokenType, long expiresIn, Profile profile) {
    }
}
