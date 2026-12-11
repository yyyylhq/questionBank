package com.questionbank.taxonomy.entity;

public final class NewTaxonomyRow {

    private Long id;
    private final long parentId;
    private final String code;
    private final String name;
    private final long sortOrder;

    public NewTaxonomyRow(long parentId, String code, String name, long sortOrder) {
        this.parentId = parentId;
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public long getParentId() {
        return parentId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public long getSortOrder() {
        return sortOrder;
    }
}
