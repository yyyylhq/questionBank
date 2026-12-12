package com.questionbank.taxonomy.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.questionbank.taxonomy.entity.TaxonomyRow;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class TaxonomyDtos {

    private TaxonomyDtos() {
    }

    public static final String SUBJECT_CODE = "[A-Za-z0-9]{1,16}";

    public record SubjectDetails(
            @NotBlank @Size(max = 100) String name,
            @PositiveOrZero @Max(4_294_967_295L) Long sortOrder,
            @NotBlank @jakarta.validation.constraints.Pattern(regexp = SUBJECT_CODE) String code
    ) {}

    public record Details(
            @NotBlank @Size(max = 100) String name,
            @PositiveOrZero @Max(4_294_967_295L) Long sortOrder
    ) {
        @JsonAnySetter
        public void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Only name and sortOrder are accepted");
        }
    }

    public record Status(@NotNull Boolean active) {
        @JsonAnySetter
        public void rejectUnknown(String property, Object value) {
            throw new IllegalArgumentException("Only active is accepted");
        }
    }

    public record Node(long id, Long parentId, String code, String name, long sortOrder, boolean active) {
        public static Node from(TaxonomyRow row) {
            return new Node(row.id(), row.parentId(), row.code(), row.name(), row.sortOrder(), row.active());
        }
    }

    public record TreeNode(long id, Long parentId, String code, String name, long sortOrder, boolean active,
                           List<TreeNode> children) {
        public static TreeNode from(TaxonomyRow row, List<TreeNode> children) {
            return new TreeNode(row.id(), row.parentId(), row.code(), row.name(), row.sortOrder(), row.active(), children);
        }
    }

    public record SectionPage(List<Node> records, long page, long size, long total) {
    }
}
