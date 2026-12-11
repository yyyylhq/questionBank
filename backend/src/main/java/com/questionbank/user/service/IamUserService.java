package com.questionbank.user.service;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.entity.IamRole;
import com.questionbank.user.entity.IamUser;
import com.questionbank.user.entity.IamUserRole;
import com.questionbank.user.mapper.IamRoleMapper;
import com.questionbank.user.mapper.IamUserMapper;
import com.questionbank.user.mapper.IamUserRoleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
public class IamUserService {

    private static final Logger LOG = LoggerFactory.getLogger(IamUserService.class);

    private final IamUserMapper users;
    private final IamRoleMapper roles;
    private final IamUserRoleMapper userRoles;
    private final PasswordEncoder passwords;

    public IamUserService(IamUserMapper users, IamRoleMapper roles, IamUserRoleMapper userRoles,
                          PasswordEncoder passwords) {
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.passwords = passwords;
    }

    public IamDtos.UserPage list(long page, long size) {
        var result = users.selectPage(Page.of(page, size), Wrappers.<IamUser>lambdaQuery()
                .select(IamUser::getId, IamUser::getUsername, IamUser::getDisplayName, IamUser::getIsActive,
                        IamUser::getCreatedAt, IamUser::getUpdatedAt)
                .orderByAsc(IamUser::getId));
        return new IamDtos.UserPage(result.getRecords().stream().map(IamDtos.UserView::from).toList(),
                page, size, result.getTotal());
    }

    public IamDtos.UserView get(long id) {
        return IamDtos.UserView.from(requireUser(id, false));
    }

    public List<IamDtos.RoleView> listRoles() {
        return roles.selectList(Wrappers.<IamRole>lambdaQuery().orderByAsc(IamRole::getId))
                .stream().map(IamDtos.RoleView::from).toList();
    }

    public List<IamDtos.RoleView> getRoles(long id) {
        requireUser(id, false);
        return assignedRoles(id);
    }

    public IamDtos.Profile activeProfile(long id) {
        var user = users.selectById(id);
        if (user == null || !Boolean.TRUE.equals(user.getIsActive())) {
            throw new BadCredentialsException("Account is unavailable");
        }
        return new IamDtos.Profile(IamDtos.UserView.from(user), assignedRoles(id));
    }

    public IamUser findByUsername(String username) {
        return users.selectOne(Wrappers.<IamUser>lambdaQuery().eq(IamUser::getUsername, username));
    }

    @Transactional
    public IamDtos.UserView create(long actor, IamDtos.CreateUser request) {
        var desired = resolveRoles(request.roleIds());
        var user = insertUser(request.username(), request.displayName(), request.password());
        for (var role : desired) {
            assign(user.getId(), role.getId());
        }
        audit(actor, user.getId(), "create", "roleIds=" + desired.stream().map(IamRole::getId).toList());
        return get(user.getId());
    }

    @Transactional
    public long bootstrapAdmin(String username, String password) {
        if (username == null || username.isBlank() || username.length() > 64
                || username.codePoints().anyMatch(Character::isISOControl) || password == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid administrator bootstrap credentials");
        }
        // The seeded ADMIN row serializes concurrent bootstrap commands.
        var admin = roles.selectOne(Wrappers.<IamRole>lambdaQuery()
                .eq(IamRole::getCode, "ADMIN").last("FOR UPDATE"));
        if (admin == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The ADMIN role has not been initialized");
        }
        var existing = userRoles.selectOne(Wrappers.<IamUserRole>lambdaQuery()
                .select(IamUserRole::getId).eq(IamUserRole::getRoleId, admin.getId()).last("LIMIT 1 FOR UPDATE"));
        if (existing != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An ADMIN user already exists");
        }
        var user = insertUser(username, username, password);
        assign(user.getId(), admin.getId());
        audit(null, user.getId(), "bootstrap-admin", "roleId=" + admin.getId());
        return user.getId();
    }

    private IamUser insertUser(String username, String displayName, String password) {
        var user = new IamUser();
        user.setUsername(username);
        user.setDisplayName(displayName);
        user.setPasswordHash(encodeNewPassword(password));
        user.setIsActive(true);
        try {
            users.insert(user);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That username already exists");
        }
        return user;
    }

    @Transactional
    public IamDtos.UserView update(long actor, long id, IamDtos.UpdateUser request) {
        requireUser(id, true);
        try {
            users.update(Wrappers.<IamUser>lambdaUpdate().eq(IamUser::getId, id)
                    .set(IamUser::getUsername, request.username()).set(IamUser::getDisplayName, request.displayName()));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That username already exists");
        }
        audit(actor, id, "update-profile", "");
        return get(id);
    }

    @Transactional
    public IamDtos.UserView setStatus(long actor, long id, boolean active) {
        requireUser(id, true);
        users.update(Wrappers.<IamUser>lambdaUpdate().eq(IamUser::getId, id)
                .set(IamUser::getIsActive, active));
        audit(actor, id, "update-status", "active=" + active);
        return get(id);
    }

    @Transactional
    public List<IamDtos.RoleView> replaceRoles(long actor, long id, List<Long> roleIds) {
        requireUser(id, true);
        var desired = resolveRoles(roleIds);
        var desiredIds = new LinkedHashSet<>(desired.stream().map(IamRole::getId).toList());
        var current = assignments(id);
        var currentIds = new LinkedHashSet<>(current.stream().map(IamUserRole::getRoleId).toList());
        var removed = currentIds.stream().filter(role -> !desiredIds.contains(role)).toList();
        if (!removed.isEmpty()) {
            userRoles.delete(Wrappers.<IamUserRole>lambdaQuery()
                    .eq(IamUserRole::getUserId, id).in(IamUserRole::getRoleId, removed));
        }
        for (long roleId : desiredIds) {
            if (!currentIds.contains(roleId)) {
                assign(id, roleId);
            }
        }
        audit(actor, id, "replace-roles", "roleIds=" + desiredIds);
        return desired.stream().map(IamDtos.RoleView::from).toList();
    }

    @Transactional
    public void changePassword(long actor, IamDtos.ChangePassword request) {
        var user = requireUser(actor, true);
        if (!Boolean.TRUE.equals(user.getIsActive()) || !fitsBcrypt(request.currentPassword())
                || !passwords.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid current credentials");
        }
        users.update(Wrappers.<IamUser>lambdaUpdate().eq(IamUser::getId, actor)
                .set(IamUser::getPasswordHash, encodeNewPassword(request.newPassword())));
        audit(actor, actor, "change-password", "");
    }

    static boolean fitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private String encodeNewPassword(String password) {
        if (!fitsBcrypt(password) || password.codePointCount(0, password.length()) < 12
                || password.codePoints().noneMatch(Character::isLetter)
                || password.codePoints().noneMatch(c -> !Character.isLetter(c) && !Character.isWhitespace(c))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use at least 12 characters, mixing letters with numbers or symbols, and at most 72 UTF-8 bytes");
        }
        return passwords.encode(password);
    }

    private IamUser requireUser(long id, boolean lock) {
        var user = lock ? users.selectOne(Wrappers.<IamUser>lambdaQuery()
                .eq(IamUser::getId, id).last("FOR UPDATE")) : users.selectById(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        return user;
    }

    private List<IamUserRole> assignments(long id) {
        return userRoles.selectList(Wrappers.<IamUserRole>lambdaQuery().eq(IamUserRole::getUserId, id));
    }

    private List<IamDtos.RoleView> assignedRoles(long id) {
        return resolveRoles(assignments(id).stream().map(IamUserRole::getRoleId).toList())
                .stream().map(IamDtos.RoleView::from).toList();
    }

    private List<IamRole> resolveRoles(List<Long> ids) {
        Set<Long> unique = new LinkedHashSet<>(ids);
        if (unique.isEmpty()) {
            return List.of();
        }
        var found = roles.selectList(Wrappers.<IamRole>lambdaQuery().in(IamRole::getId, unique)
                .orderByAsc(IamRole::getId));
        if (found.size() != unique.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role ID");
        }
        return found;
    }

    private void assign(long userId, long roleId) {
        var link = new IamUserRole();
        link.setUserId(userId);
        link.setRoleId(roleId);
        userRoles.insert(link);
    }

    private void audit(Long actor, long target, String operation, String detail) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                LOG.info("IAM operation={} actorId={} userId={} {}", operation, actor, target, detail);
            }
        });
    }
}
