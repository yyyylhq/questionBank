package com.questionbank.taxonomy.mapper;

import java.math.BigInteger;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.questionbank.taxonomy.entity.NewTaxonomyRow;
import com.questionbank.taxonomy.entity.TaxonomyRow;
import org.apache.ibatis.annotations.Param;

public interface TaxonomyMapper {

    TaxonomyRow find(@Param("level") TaxonomyLevel level, @Param("id") long id);

    TaxonomyRow lock(@Param("level") TaxonomyLevel level, @Param("id") long id,
                     @Param("exclusive") boolean exclusive);

    List<TaxonomyRow> list(@Param("level") TaxonomyLevel level, @Param("parentId") Long parentId,
                           @Param("active") Boolean active);

    List<TaxonomyRow> treeRows(@Param("level") TaxonomyLevel level, @Param("stageId") Long stageId,
                              @Param("subjectId") Long subjectId, @Param("enabledOnly") boolean enabledOnly);

    IPage<TaxonomyRow> pageSections(Page<TaxonomyRow> page, @Param("subjectId") Long subjectId,
                                    @Param("active") Boolean active, @Param("enabledPathOnly") boolean enabledPathOnly);

    Long lockEnabledChild(@Param("level") TaxonomyLevel level, @Param("parentId") long parentId);

    boolean existsSubjectCode(@Param("code") String code);

    int insert(@Param("level") TaxonomyLevel level, @Param("node") NewTaxonomyRow node);

    int advance(@Param("level") TaxonomyLevel level, @Param("id") long id, @Param("next") BigInteger next);

    int updateDetails(@Param("level") TaxonomyLevel level, @Param("id") long id,
                      @Param("name") String name, @Param("sortOrder") Long sortOrder);

    int updateStatus(@Param("level") TaxonomyLevel level, @Param("id") long id, @Param("active") boolean active);
}
