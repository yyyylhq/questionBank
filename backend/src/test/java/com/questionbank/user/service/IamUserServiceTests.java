package com.questionbank.user.service;

import java.util.List;

import com.questionbank.user.dto.IamDtos;
import com.questionbank.user.entity.IamRole;
import com.questionbank.user.entity.IamUser;
import com.questionbank.user.entity.IamUserRole;
import com.questionbank.user.mapper.IamRoleMapper;
import com.questionbank.user.mapper.IamUserMapper;
import com.questionbank.user.mapper.IamUserRoleMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IamUserServiceTests {

    private final IamUserMapper users = mock(IamUserMapper.class);
    private final IamRoleMapper roles = mock(IamRoleMapper.class);
    private final IamUserRoleMapper links = mock(IamUserRoleMapper.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final IamUserService service = new IamUserService(users, roles, links, passwords);

    @Test
    void replacesOnlyChangedRoleAssignmentsAndCollapsesDuplicateInput() {
        var user = new IamUser();
        user.setId(12L);
        when(users.selectOne(any())).thenReturn(user);
        var desired = new IamRole();
        desired.setId(3L);
        desired.setCode("REVIEWER");
        when(roles.selectList(any())).thenReturn(List.of(desired));
        var previous = new IamUserRole();
        previous.setUserId(12L);
        previous.setRoleId(2L);
        when(links.selectList(any())).thenReturn(List.of(previous));

        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.replaceRoles(1L, 12L, List.of(3L, 3L)))
                    .extracting(IamDtos.RoleView::id).containsExactly(3L);
            verify(links).delete(any());
            var assignment = ArgumentCaptor.forClass(IamUserRole.class);
            verify(links).insert(assignment.capture());
            assertThat(assignment.getValue().getUserId()).isEqualTo(12L);
            assertThat(assignment.getValue().getRoleId()).isEqualTo(3L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rejectsWeakAndOverlongUtf8PasswordsBeforeCallingEncoder() {
        for (String secret : List.of("onlylettersforme", "tiny-1", "字".repeat(24) + "1")) {
            var request = new IamDtos.CreateUser("fixture", "Fixture", secret, List.of());
            assertThatThrownBy(() -> service.create(1, request))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasMessageContaining("400");
        }
        verifyNoInteractions(passwords, users, links);
    }
}
