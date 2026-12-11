package com.questionbank.taxonomy.entity;

import java.math.BigInteger;

public record TaxonomyRow(long id, Long parentId, String code, String name, long sortOrder,
                          boolean active, BigInteger nextChildNo) {
}
