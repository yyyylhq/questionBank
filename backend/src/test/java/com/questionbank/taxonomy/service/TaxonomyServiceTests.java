package com.questionbank.taxonomy.service;

import java.math.BigInteger;

import com.questionbank.taxonomy.dto.TaxonomyDtos.Details;
import com.questionbank.taxonomy.entity.NewTaxonomyRow;
import com.questionbank.taxonomy.entity.TaxonomyRow;
import com.questionbank.taxonomy.mapper.TaxonomyLevel;
import com.questionbank.taxonomy.mapper.TaxonomyMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaxonomyServiceTests {

    private final TaxonomyMapper mapper = mock(TaxonomyMapper.class);
    private final TaxonomyService service = new TaxonomyService(mapper);

    @Test
    void acceptsManualCodesAndRejectsPathSeparators() {
        var stage = new TaxonomyRow(1, null, "SENIOR", "高中", 0L, true, null);
        when(mapper.find(TaxonomyLevel.STAGE, 1L)).thenReturn(stage);
        when(mapper.lock(TaxonomyLevel.STAGE, 1L, true)).thenReturn(stage);
        when(mapper.insert(eq(TaxonomyLevel.SUBJECT), any())).thenAnswer(invocation -> {
            invocation.<NewTaxonomyRow>getArgument(1).setId(2L);
            return 1;
        });
        var details = new Details("数学", null);
        assertThat(service.createSubject(1L, details, "Math1").code()).isEqualTo("Math1");
        assertThatThrownBy(() -> service.createSubject(1L, details, "A-1"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void allocatesFromLockedCurrentCounterInsteadOfInitialRead() {
        var stage = new TaxonomyRow(1, null, "JUNIOR", "初中", 0L, true, null);
        when(mapper.find(TaxonomyLevel.STAGE, 1L)).thenReturn(stage);
        when(mapper.lock(TaxonomyLevel.STAGE, 1L, false)).thenReturn(stage);
        when(mapper.find(TaxonomyLevel.SUBJECT, 22L)).thenReturn(subject("a", BigInteger.ZERO));
        when(mapper.lock(TaxonomyLevel.SUBJECT, 22L, true)).thenReturn(subject("a", BigInteger.TEN));
        when(mapper.insert(eq(TaxonomyLevel.SECTION), any(NewTaxonomyRow.class))).thenAnswer(invocation -> {
            NewTaxonomyRow row = invocation.getArgument(1);
            row.setId(50L);
            assertThat(row.getCode()).isEqualTo("a-10");
            return 1;
        });

        assertThat(service.createChild(TaxonomyLevel.SECTION, 22L, new Details("阅读", null), null).code())
                .isEqualTo("a-10");
        var ordered = inOrder(mapper);
        ordered.verify(mapper).lock(TaxonomyLevel.STAGE, 1L, false);
        ordered.verify(mapper).lock(TaxonomyLevel.SUBJECT, 22L, true);
        ordered.verify(mapper).advance(TaxonomyLevel.SUBJECT, 22L, BigInteger.valueOf(11));
        ordered.verify(mapper).insert(eq(TaxonomyLevel.SECTION), any(NewTaxonomyRow.class));
    }

    @Test
    void refusesAParentCodeOutsideItsActualHierarchy() {
        var stage = new TaxonomyRow(1, null, "JUNIOR", "初中", 0L, true, null);
        var subject = subject("a", BigInteger.ONE);
        var section = new TaxonomyRow(44, 22L, "A-0", "错误路径", 0L, true, BigInteger.ZERO);
        when(mapper.find(TaxonomyLevel.STAGE, 1L)).thenReturn(stage);
        when(mapper.lock(TaxonomyLevel.STAGE, 1L, false)).thenReturn(stage);
        when(mapper.find(TaxonomyLevel.SUBJECT, 22L)).thenReturn(subject);
        when(mapper.lock(TaxonomyLevel.SUBJECT, 22L, false)).thenReturn(subject);
        when(mapper.find(TaxonomyLevel.SECTION, 44L)).thenReturn(section);
        when(mapper.lock(TaxonomyLevel.SECTION, 44L, true)).thenReturn(section);

        assertThatThrownBy(() -> service.createChild(TaxonomyLevel.POINT, 44L, new Details("阅读", null), null))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        verify(mapper, never()).insert(any(), any());
        verify(mapper, never()).advance(any(), eq(44L), any());
    }

    private static TaxonomyRow subject(String code, BigInteger next) {
        return new TaxonomyRow(22, 1L, code, "语文", 0L, true, next);
    }
}
