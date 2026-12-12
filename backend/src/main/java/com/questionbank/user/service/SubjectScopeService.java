package com.questionbank.user.service;

import java.util.List;

import com.questionbank.user.dto.IamDtos.SubjectScopes;
import com.questionbank.user.dto.IamDtos.SubjectGrant;
import com.questionbank.user.mapper.SubjectScopeMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
public class SubjectScopeService {
    private final SubjectScopeMapper mapper;

    public SubjectScopeService(SubjectScopeMapper mapper) {
        this.mapper = mapper;
    }

    public List<SubjectGrant> grants(long user) {
        return mapper.grants(user);
    }

    public boolean canReview(long user) {
        return !mapper.subjects(user, "REVIEWER").isEmpty();
    }

    public boolean canUpload(long user) {
        return !mapper.subjects(user, "UPLOADER").isEmpty();
    }

    @Transactional(readOnly = true)
    public SubjectScopes get(long user) {
        return new SubjectScopes(mapper.subjects(user, "UPLOADER"), mapper.subjects(user, "REVIEWER"));
    }

    @Transactional
    public SubjectScopes replace(long actor, long user, SubjectScopes scopes) {
        if (mapper.lockUser(user) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (mapper.assignment(user, "ADMIN") != null) throw new ResponseStatusException(HttpStatus.CONFLICT);
        replaceRole(actor, user, "UPLOADER", scopes.upload());
        replaceRole(actor, user, "REVIEWER", scopes.review());
        IamUserService.audit(actor, user, "replace-subject-scopes",
                "upload=" + scopes.upload() + " review=" + scopes.review());
        return get(user);
    }

    private void replaceRole(long actor, long user, String role, List<Long> subjects) {
        Long assignment = mapper.assignment(user, role);
        if (assignment == null) {
            if (!subjects.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return;
        }
        mapper.clear(assignment);
        if (!subjects.isEmpty() && mapper.grant(assignment, subjects, actor) != subjects.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or duplicate subject");
        }
    }
}
