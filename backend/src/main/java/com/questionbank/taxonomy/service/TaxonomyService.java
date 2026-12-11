package com.questionbank.taxonomy.service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Details;
import com.questionbank.taxonomy.dto.TaxonomyDtos.Node;
import com.questionbank.taxonomy.dto.TaxonomyDtos.SectionPage;
import com.questionbank.taxonomy.dto.TaxonomyDtos.TreeNode;
import com.questionbank.taxonomy.entity.NewTaxonomyRow;
import com.questionbank.taxonomy.entity.TaxonomyRow;
import com.questionbank.taxonomy.mapper.TaxonomyLevel;
import com.questionbank.taxonomy.mapper.TaxonomyMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
@Transactional(readOnly = true)
public class TaxonomyService {

    private static final BigInteger MAX_SEQUENCE = BigInteger.TWO.pow(64).subtract(BigInteger.ONE);
    private static final Pattern ROOT_CODE = Pattern.compile("[A-Za-z]");
    private static final Pattern NUMBER = Pattern.compile("0|[1-9][0-9]{0,19}");
    private final TaxonomyMapper mapper;

    public TaxonomyService(TaxonomyMapper mapper) {
        this.mapper = mapper;
    }

    public List<Node> stages(Boolean active) {
        return mapper.list(TaxonomyLevel.STAGE, null, active).stream().map(Node::from).toList();
    }

    public List<Node> children(TaxonomyLevel level, long parentId, Boolean active) {
        var path = readPath(level.parent(), parentId);
        if (Boolean.TRUE.equals(active) && path.stream().anyMatch(row -> !row.active())) {
            return List.of();
        }
        return mapper.list(level, parentId, active).stream().map(Node::from).toList();
    }

    public SectionPage sections(Long subjectId, Boolean active, long page, long size) {
        var result = mapper.pageSections(Page.of(page, size), subjectId, active, Boolean.TRUE.equals(active));
        return new SectionPage(result.getRecords().stream().map(Node::from).toList(), page, size, result.getTotal());
    }

    public List<TreeNode> tree(Long stageId, Long subjectId, Boolean active) {
        boolean enabledOnly = Boolean.TRUE.equals(active);
        boolean inactiveOnly = Boolean.FALSE.equals(active);
        var roots = mapper.treeRows(TaxonomyLevel.STAGE, stageId, subjectId, enabledOnly);
        var children = new EnumMap<TaxonomyLevel, Map<Long, List<TaxonomyRow>>>(TaxonomyLevel.class);
        for (var level : TaxonomyLevel.values()) {
            if (level != TaxonomyLevel.STAGE) {
                children.put(level, mapper.treeRows(level, stageId, subjectId, enabledOnly).stream()
                        .collect(Collectors.groupingBy(TaxonomyRow::parentId)));
            }
        }
        return roots.stream().map(row -> branch(TaxonomyLevel.STAGE, row, children, inactiveOnly, false))
                .filter(Objects::nonNull).toList();
    }

    @Transactional
    public Node createSubject(long stageId, Details details) {
        var stage = lockPath(TaxonomyLevel.STAGE, stageId).getFirst();
        requireEnabled(List.of(stage));
        String code = subjectCode(stage.code(), details.name());
        if (mapper.existsSubjectCode(code)) {
            throw conflict("Subject code is already in use");
        }
        return insert(TaxonomyLevel.SUBJECT, stageId, code, details);
    }

    @Transactional
    public Node createChild(TaxonomyLevel level, long parentId, Details details) {
        var parentLevel = level.parent();
        var path = lockPath(parentLevel, parentId);
        requireEnabled(path);
        var parent = path.getLast();
        var next = parent.nextChildNo();
        if (next == null || next.signum() < 0 || next.compareTo(MAX_SEQUENCE) >= 0) {
            throw conflict("Classification sequence is exhausted or invalid");
        }

        mapper.advance(parentLevel, parentId, next.add(BigInteger.ONE));
        return insert(level, parentId, parent.code() + "-" + next, details);
    }

    @Transactional
    public Node update(TaxonomyLevel level, long id, Details details) {
        lockPath(level, id);
        mapper.updateDetails(level, id, details.name().strip(), details.sortOrder());
        return Node.from(requireNode(mapper.find(level, id)));
    }

    @Transactional
    public Node setStatus(TaxonomyLevel level, long id, boolean active) {
        var path = lockPath(level, id);
        var node = path.getLast();
        if (node.active() == active) return Node.from(node);
        if (active) {
            requireEnabled(path.subList(0, path.size() - 1));
        } else if (level != TaxonomyLevel.CATEGORY && mapper.lockEnabledChild(level.child(), id) != null) {
            throw conflict("Disable enabled child classifications first");
        }
        mapper.updateStatus(level, id, active);
        return new Node(node.id(), node.parentId(), node.code(), node.name(), node.sortOrder(), active);
    }

    private Node insert(TaxonomyLevel level, long parentId, String code, Details details) {
        long sortOrder = details.sortOrder() == null ? 0L : details.sortOrder();
        var node = new NewTaxonomyRow(parentId, code, details.name().strip(), sortOrder);
        try {
            mapper.insert(level, node);
        } catch (DuplicateKeyException exception) {
            throw conflict("Classification code or subject name is already in use");
        }
        return new Node(node.getId(), parentId, code, node.getName(), sortOrder, true);
    }

    private List<TaxonomyRow> readPath(TaxonomyLevel level, long id) {
        var path = new ArrayList<TaxonomyRow>();
        var current = level;
        var row = requireNode(mapper.find(current, id));
        path.add(row);
        while (current != TaxonomyLevel.STAGE) {
            current = current.parent();
            row = requireNode(mapper.find(current, row.parentId()));
            path.add(row);
        }
        Collections.reverse(path);
        return path;
    }

    private List<TaxonomyRow> lockPath(TaxonomyLevel level, long id) {
        var path = readPath(level, id);
        var locked = new ArrayList<TaxonomyRow>();
        for (int index = 0; index < path.size(); index++) {
            var current = TaxonomyLevel.values()[index];
            var row = requireNode(mapper.lock(current, path.get(index).id(), current == level));
            if (index > 0) validateCode(current, locked.getLast(), row);
            locked.add(row);
        }
        return locked;
    }

    private static void validateCode(TaxonomyLevel level, TaxonomyRow parent, TaxonomyRow row) {
        if (!Objects.equals(row.parentId(), parent.id())) {
            throw conflict("Classification parent changed");
        }
        if (level == TaxonomyLevel.SUBJECT) {
            if (ROOT_CODE.matcher(row.code()).matches()) return;
        } else {
            String prefix = parent.code() + "-";
            if (row.code().startsWith(prefix)) {
                String suffix = row.code().substring(prefix.length());
                if (NUMBER.matcher(suffix).matches() && new BigInteger(suffix).compareTo(MAX_SEQUENCE) < 0) return;
            }
        }
        throw conflict("Classification code does not match its parent path");
    }

    static String subjectCode(String stageCode, String name) {
        if ("语文".equals(name.strip())) {
            if ("SENIOR".equals(stageCode)) return "A";
            if ("JUNIOR".equals(stageCode)) return "a";
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No approved subject code for this stage and name");
    }

    private static void requireEnabled(List<TaxonomyRow> path) {
        if (path.stream().anyMatch(row -> !row.active())) {
            throw conflict("An ancestor classification is inactive");
        }
    }

    private static TaxonomyRow requireNode(TaxonomyRow row) {
        if (row == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Classification not found");
        }
        return row;
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    private static TreeNode branch(TaxonomyLevel level, TaxonomyRow row,
                                   Map<TaxonomyLevel, Map<Long, List<TaxonomyRow>>> children,
                                   boolean inactiveOnly, boolean inactiveAncestor) {
        boolean inactivePath = inactiveAncestor || !row.active();
        List<TreeNode> descendants = level == TaxonomyLevel.CATEGORY ? List.of() :
                children.get(level.child()).getOrDefault(row.id(), List.of()).stream()
                        .map(child -> branch(level.child(), child, children, inactiveOnly, inactivePath))
                        .filter(Objects::nonNull).toList();
        if (inactiveOnly && !inactivePath && descendants.isEmpty()) return null;
        return TreeNode.from(row, descendants);
    }
}
