package com.questionbank.common.mybatis;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.questionbank.taxonomy.entity.EducationStage;
import com.questionbank.taxonomy.entity.Grade;
import com.questionbank.taxonomy.mapper.EducationStageMapper;
import com.questionbank.taxonomy.mapper.GradeMapper;
import com.questionbank.user.entity.IamRole;
import com.questionbank.user.mapper.IamRoleMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("dev")
class MySqlPersistenceIT {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EducationStageMapper stages;

    @Autowired
    private GradeMapper grades;

    @Autowired
    private IamRoleMapper roles;

    @Autowired
    private SqlSessionFactory sqlSessionFactory;

    @Test
    void connectsToTheMysqlTestSchemaWithUtcSession() throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT DATABASE(), VERSION(), @@session.time_zone")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("question_bank");
            assertThat(result.getString(2)).startsWith("8.4.13");
            assertThat(result.getString(3)).isEqualTo("+00:00");
        }
    }

    @Test
    void readsStagesAndFindsOneById() {
        var rows = stages.selectList(Wrappers.<EducationStage>lambdaQuery().orderByAsc(EducationStage::getId));
        assertThat(rows).extracting(EducationStage::getCode).containsExactly("JUNIOR", "SENIOR");
        var row = stages.selectById(rows.getFirst().getId());
        assertThat(row.getCode()).isEqualTo("JUNIOR");
        assertThat(row.getIsActive()).isTrue();
        assertThat(row.getSortOrder()).isZero();
        assertThat(row.getCreatedAt()).isNotNull();
        assertThat(row.getUpdatedAt()).isNotNull();
    }

    @Test
    void readsGradesAndFindsOneById() {
        var rows = grades.selectList(Wrappers.<Grade>lambdaQuery().orderByAsc(Grade::getLevelOrder));
        assertThat(rows).extracting(Grade::getCode).containsExactly("J1", "J2", "J3", "S1", "S2", "S3");
        var row = grades.selectById(rows.getLast().getId());
        assertThat(row.getLevelOrder()).isEqualTo(6);
        assertThat(stages.selectById(row.getStageId()).getCode()).isEqualTo("SENIOR");
        assertThat(row.getIsActive()).isTrue();
    }

    @Test
    void readsRolesAndFindsOneById() {
        var rows = roles.selectList(null);
        assertThat(rows).extracting(IamRole::getCode).containsExactlyInAnyOrder("ADMIN", "UPLOADER", "REVIEWER");
        var row = roles.selectById(rows.getFirst().getId());
        assertThat(row.getCode()).isEqualTo(rows.getFirst().getCode());
        assertThat(row.getCreatedAt()).isNotNull();
    }

    @Test
    void pagesGradesWithServerSideCountAndStableOrdering() {
        var page = grades.selectPage(Page.of(2, 2),
                Wrappers.<Grade>lambdaQuery().orderByAsc(Grade::getLevelOrder));
        assertThat(page.getTotal()).isEqualTo(6);
        assertThat(page.getPages()).isEqualTo(3);
        assertThat(page.getRecords()).extracting(Grade::getCode).containsExactly("J3", "S1");
    }

    @Test
    void roundTripsJsonAndBothNullsThroughMysqlWithoutWritingRows() throws Exception {
        var handler = sqlSessionFactory.getConfiguration().getTypeHandlerRegistry().getTypeHandler(JsonNode.class);
        assertThat(handler).isInstanceOf(JsonDocumentTypeHandler.class);
        var mapper = JsonMapper.builder().build();
        var document = mapper.createObjectNode();
        document.put("type", "doc");
        var math = document.putArray("content").addObject();
        math.put("type", "blockMath");
        math.putObject("attrs").put("latex", "\\sum_{i=1}^{3} i");
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("SELECT CAST(? AS JSON), CAST(? AS JSON), CAST(? AS JSON)")) {
            handler.setParameter(statement, 1, document, JdbcType.VARCHAR);
            handler.setParameter(statement, 2, NullNode.getInstance(), JdbcType.VARCHAR);
            handler.setParameter(statement, 3, null, JdbcType.VARCHAR);
            try (var result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(handler.getResult(result, 1)).isEqualTo(document);
                assertThat(handler.getResult(result, 2)).isEqualTo(NullNode.getInstance());
                assertThat(handler.getResult(result, 3)).isNull();
            }
        }
    }
}
