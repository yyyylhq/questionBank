package com.questionbank.taxonomy.mapper;

/** Table and FK identifiers come exclusively from this enum, never from request text. */
public enum TaxonomyLevel {
    STAGE("education_stage", null, false),
    SUBJECT("subject", "stage_id", true),
    SECTION("knowledge_section", "subject_id", true),
    POINT("knowledge_point", "knowledge_section_id", true),
    CATEGORY("question_category", "knowledge_point_id", false);

    private final String table;
    private final String parentColumn;
    private final boolean counter;

    TaxonomyLevel(String table, String parentColumn, boolean counter) {
        this.table = table;
        this.parentColumn = parentColumn;
        this.counter = counter;
    }

    public String getTable() {
        return table;
    }

    public String getParentColumn() {
        return parentColumn;
    }

    public boolean isCounter() {
        return counter;
    }

    public TaxonomyLevel parent() {
        return values()[ordinal() - 1];
    }

    public TaxonomyLevel child() {
        return values()[ordinal() + 1];
    }
}
