# 第一阶段 ER 模型

## 设计审计

| 审计项 | 问题与设计处理 |
| --- | --- |
| 双向版本外键 | InnoDB 外键即时检查。先建 `question`，再建带归属外键的 `question_version`，最后补题目上的两个指针外键。新增题目在同一事务中依次插入空指针主表、首个版本、回填最新指针。 |
| 版本归属 | 单列外键允许跨题引用。两个指针均用 `(id,版本ID)` 引用 `question_version(question_id,id)`。外键限定归属，Service 校验指针语义。 |
| 分类路径 | Service 在同一事务统一校验版本指定的知识点是主题型的直接父级，并核对版本学段、科目。副题型可跨板块和知识点，但须同学段、同科目且与主题型不同。 |
| 分类编码 | 科目用区分大小写的单字符根编码，完整映射待确认。Service 锁父节点，用 next_child_no 生成与完整父级编码一致的子编码。初始化时校验完整路径和计数器，创建后保护分类父级、编码及年级归属。 |
| 最低年级归属 | 版本保存从主题型推导的学段和科目。复合外键将最低年级限定在版本学段，Service 校验冗余值和分类路径一致。 |
| 图片归属 | 单列选项外键允许跨版本引用。另加资源到版本的直接外键及版本与选项的复合外键。CHECK 控制空值，生成列参与唯一键，消除普通唯一键遇 NULL 无法去重的问题。 |
| 待审核并发 | 同题允许多个 DRAFT。Service 锁定题目后仅允许 latest_version_id 指向的 DRAFT 提交，过时草稿须先复制为新版本。数据库用生成列和唯一键限制同题最多一个 PENDING。 |
| MySQL 兼容性 | 使用即时外键、显式唯一父键、行内 CHECK、虚拟生成列和二级唯一索引。生成列均不参与外键，CHECK 不直接引用自增列。当前完成文档级核对，实际 DDL 兼容性留待迁移阶段验证。 |
| 索引 | 所有外键逐一核对了父键完整性与子索引最左列顺序。分类的反查和资源删除检查也有对应索引。 |
| 删除与审核历史 | 逻辑删除只更新题目行，保留版本指针和所有历史数据。审核表保留原有版本外键。Service 只允许新增和查询，应用数据库账号尽可能只授予该表的 SELECT 和 INSERT，并限制 UPDATE 和 DELETE。 |
| Java 映射 | 各表使用单列主键，复合键作为数据库约束。跨表事务、锁定查询和条件状态更新使用专用 Mapper 操作。 |

兼容性依据见 [MySQL 外键](https://dev.mysql.com/doc/refman/8.4/en/create-table-foreign-keys.html)、[CHECK](https://dev.mysql.com/doc/refman/8.4/en/create-table-check-constraints.html)和[生成列索引](https://dev.mysql.com/doc/refman/8.4/en/create-table-secondary-indexes.html)。

## ER 图

虚线表示非标识关系，所有子表均有独立的 `id` 主键。图中题目拥有至少一个版本表示成功提交事务后的业务基数，建题事务内部可暂时为零。指针在相反方向上的最大一条由版本归属约束及版本全局唯一 ID 推导。复合外键的列序见图后说明。

```mermaid
erDiagram
    education_stage {
        BIGINT id PK
    }
    subject {
        BIGINT id PK
        BIGINT stage_id FK
    }
    grade {
        BIGINT id PK
        BIGINT stage_id FK
    }
    knowledge_section {
        BIGINT id PK
        BIGINT subject_id FK
    }
    knowledge_point {
        BIGINT id PK
        BIGINT knowledge_section_id FK
    }
    question_category {
        BIGINT id PK
        BIGINT knowledge_point_id FK
    }
    iam_user {
        BIGINT id PK
    }
    iam_role {
        BIGINT id PK
    }
    iam_user_role {
        BIGINT id PK
        BIGINT user_id FK
        BIGINT role_id FK
    }
    question_type {
        BIGINT id PK
    }
    school {
        BIGINT id PK
    }
    question {
        BIGINT id PK, FK
        BIGINT created_by FK
        BIGINT current_version_id FK
        BIGINT latest_version_id FK
        BIGINT deleted_by FK
    }
    question_version {
        BIGINT id PK
        BIGINT question_id FK
        BIGINT stage_id FK
        BIGINT subject_id FK
        BIGINT primary_category_id FK
        BIGINT min_grade_id FK
        BIGINT question_type_id FK
        BIGINT school_id FK
        BIGINT created_by FK
    }
    question_option {
        BIGINT id PK
        BIGINT question_version_id FK
    }
    question_secondary_category {
        BIGINT id PK
        BIGINT question_version_id FK
        BIGINT category_id FK
    }
    question_review {
        BIGINT id PK
        BIGINT question_version_id FK
        BIGINT reviewed_by FK
    }
    file_resource {
        BIGINT id PK
        BIGINT uploaded_by FK
    }
    question_version_resource {
        BIGINT id PK
        BIGINT question_version_id FK
        BIGINT file_resource_id FK
        BIGINT option_id FK
    }
    education_stage ||..o{ subject : "所属学段"
    education_stage ||..o{ grade : "所属学段"
    subject ||..o{ knowledge_section : "所属科目"
    knowledge_section ||..o{ knowledge_point : "所属板块"
    knowledge_point ||..o{ question_category : "所属知识点"
    iam_user ||..o{ iam_user_role : "用户"
    iam_role ||..o{ iam_user_role : "角色"
    iam_user ||..o{ question : "创建人"
    iam_user |o..o{ question : "删除人"
    question ||..|{ question_version : "归属题目"
    question_version |o..o| question : "当前版本 C1"
    question_version |o..o| question : "最新版本 C2"
    iam_user ||..o{ question_version : "版本创建人"
    subject ||..o{ question_version : "版本科目"
    grade ||..o{ question_version : "最低年级 G1"
    question_category ||..o{ question_version : "主题型"
    question_type ||..o{ question_version : "作答形式"
    school |o..o{ question_version : "来源学校"
    question_version ||..o{ question_option : "版本选项"
    question_version ||..o{ question_secondary_category : "副题型关联"
    question_category ||..o{ question_secondary_category : "副题型"
    question_version ||..o| question_review : "终审记录"
    iam_user ||..o{ question_review : "审核人"
    iam_user ||..o{ file_resource : "上传人"
    question_version ||..o{ question_version_resource : "版本资源"
    file_resource ||..o{ question_version_resource : "被引用资源"
    question_option |o..o{ question_version_resource : "选项资源 R1"
```

## 外键与关系

- 分类链由 `subject.stage_id → education_stage.id`、`knowledge_section.subject_id → subject.id`、`knowledge_point.knowledge_section_id → knowledge_section.id`、`question_category.knowledge_point_id → knowledge_point.id` 串联，均为一对多。学段另通过 `grade.stage_id` 管理年级。
- IAM 用户与角色通过 `iam_user_role.user_id、role_id` 建立多对多关系，两列组合唯一。题目的 `created_by、deleted_by`、版本的 `created_by`、审核的 `reviewed_by` 和资源的 `uploaded_by` 均指向 `iam_user.id`，其中删除人可空。
- `question_version.question_id → question.id` 建立题目与历史版本的一对多关系。C1 为 `question(id,current_version_id) → question_version(question_id,id)`，C2 为 `question(id,latest_version_id) → question_version(question_id,id)`。空指针在复合外键检查中跳过，对非空指针即时检查两列。
- 版本的 `subject_id、primary_category_id、question_type_id、school_id` 分别引用对应科目、主题型、作答形式和来源学校的主键。G1 为 `question_version(min_grade_id,stage_id) → grade(id,stage_id)`。该外键也间接保证版本学段存在。
- `question_option.question_version_id`、`question_review.question_version_id` 引用版本。版本对选项一对多，对终审记录零或一条。副题型通过 `question_secondary_category.question_version_id、category_id` 建立版本与题型的多对多关系，同一对仅一行。
- 版本和图片通过 `question_version_resource.question_version_id、file_resource_id` 建立带文档位置的多对多关系。R1 为 `question_version_resource(question_version_id,option_id) → question_option(question_version_id,id)`。非选项图片的选项 ID 为空，直接版本外键仍生效。每份文档每项资源记录一次，同一资源可出现在多个文档。

## 文档与检索

Tiptap V1 文档沿用版本和选项的 JSON 字段。文本可带白名单 marks，剪贴板表格保留合法的合并单元格。Service 校验文档并拒绝任意 HTML、CSS 及嵌套表格。题干派生的 `content_text` 保留 MySQL ngram 全文索引，原始 LaTeX 不参与全文检索。详细契约和后续检索验证见 [业务规则](business-rules.md)。

## MyBatis-Plus 映射

后端已有单 Maven 工程、Boot 4 与 MyBatis-Plus 3.5.19。所有实体可用 `Long` 和 `@TableId(type = IdType.AUTO)`，难度用 `BigDecimal`，时间以 UTC 映射 `LocalDateTime`。JSON 用 `JsonNode` 等树模型，配置对应 TypeHandler 与 `autoResultMap` 或显式结果映射，并在自定义写入语句中指定处理器。生成列从写入映射排除。复合外键无需实体复合主键。专用 Mapper 处理建题回填、条件状态更新、锁定读取、公共版本筛选及限定字段更新，显式处理需要写入 SQL NULL 的字段。逻辑删除使用专用更新同时写入三个删除字段，公共查询显式过滤。实体及实际 JDBC 往返行为在后续集成测试验证。参见 [MyBatis-Plus 注解](https://baomidou.com/en/reference/annotation/)和 [主键映射说明](https://baomidou.com/en/reference/question/)。
