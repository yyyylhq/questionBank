# 第一阶段数据字典

18 张表均使用 MySQL 8.4 LTS、InnoDB、`utf8mb4`、默认排序规则 `utf8mb4_0900_ai_ci`，行格式 `DYNAMIC`。字段标注的排序规则覆盖默认值。所有 ID 及外键使用有符号 `BIGINT`，所有 PK 均为数据库分配的正整数 `AUTO_INCREMENT`。时间字段统一按 UTC 写入和读取，列类型本身无时区。默认值「无」表示写入方提供，JSON 字段的 `NULL` 指 SQL NULL。PK、UQ、FK、IX 分别表示主键、唯一键、外键、普通索引。

所有 CHECK 均启用。外键省略显式引用动作和 MATCH 子句，使用 InnoDB 默认即时限制语义，避免级联历史数据，并避开 CHECK 与外键引用动作的限制。下表按实际索引列序标出复合键。外键子列由 PK、UQ 的完整最左前缀或列出的 IX 覆盖，父列均有显式 PK 或完整 UQ。两个生成列仅用于唯一索引。参见 [MySQL 外键](https://dev.mysql.com/doc/refman/8.4/en/create-table-foreign-keys.html)、[CHECK](https://dev.mysql.com/doc/refman/8.4/en/create-table-check-constraints.html)、[生成列索引](https://dev.mysql.com/doc/refman/8.4/en/create-table-secondary-indexes.html)和 [ngram 全文解析器](https://dev.mysql.com/doc/refman/8.4/en/fulltext-search-ngram.html)。

## 1. `education_stage`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `code` | `VARCHAR(16) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 学段编码 JUNIOR 或 SENIOR |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(code)`；CHECK `code IN ('JUNIOR','SENIOR')`、`is_active IN (0,1)`。

## 2. `subject`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `stage_id` | `BIGINT` | 否 | 无 | FK → education_stage.id，UQ2 | 所属学段 |
| `code` | `VARCHAR(1) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ1 | 全局唯一且区分大小写的单字符科目根编码，完整映射待确认 |
| `name` | `VARCHAR(100)` | 否 | 无 | UQ2 | 学段下的科目名称 |
| `next_child_no` | `BIGINT UNSIGNED` | 否 | 0 | — | 同事务锁定本父行后分配的下一子级编码编号 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ1 `(code)`、UQ2 `(stage_id,name)`；IX `(stage_id,is_active,sort_order)`；CHECK `is_active IN (0,1)`。科目编码的字母范围和学段对应关系由 Service 校验。

## 3. `grade`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `stage_id` | `BIGINT` | 否 | 无 | FK → education_stage.id，UQ3 | 所属学段 |
| `code` | `VARCHAR(2) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ1 | 年级编码 |
| `level_order` | `TINYINT UNSIGNED` | 否 | 无 | UQ2 | 全局年级顺序 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ1 `(code)`、UQ2 `(level_order)`、UQ3 `(id,stage_id)`；IX `(stage_id,level_order)`；CHECK `level_order > 0`、`is_active IN (0,1)`。

## 4. `knowledge_section`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `subject_id` | `BIGINT` | 否 | 无 | FK → subject.id | 直接父级 |
| `code` | `VARCHAR(24) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 不可变，等于完整父级编码加连字符和十进制子编号 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `next_child_no` | `BIGINT UNSIGNED` | 否 | 0 | — | 同事务锁定本父行后分配的下一子级编码编号 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(code)`；IX `(subject_id,is_active,sort_order)`；CHECK `is_active IN (0,1)`。

## 5. `knowledge_point`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `knowledge_section_id` | `BIGINT` | 否 | 无 | FK → knowledge_section.id | 直接父级 |
| `code` | `VARCHAR(48) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 不可变，等于完整父级编码加连字符和十进制子编号 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `next_child_no` | `BIGINT UNSIGNED` | 否 | 0 | — | 同事务锁定本父行后分配的下一子级编码编号 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(code)`；IX `(knowledge_section_id,is_active,sort_order)`；CHECK `is_active IN (0,1)`。

## 6. `question_category`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `knowledge_point_id` | `BIGINT` | 否 | 无 | FK → knowledge_point.id | 直接父级 |
| `code` | `VARCHAR(72) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 不可变，等于完整父级编码加连字符和十进制子编号 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(code)`；IX `(knowledge_point_id,is_active,sort_order)`；CHECK `is_active IN (0,1)`。

## 7. `iam_user`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `username` | `VARCHAR(64)` | 否 | 无 | UQ | 登录名 |
| `password_hash` | `VARCHAR(255)` | 否 | 无 | — | 应用产生的密码哈希 |
| `display_name` | `VARCHAR(100)` | 否 | 无 | — | 用户显示名 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(username)`；CHECK `is_active IN (0,1)`。账号认证方式待确认，当前按本地账号设计。

## 8. `iam_role`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `code` | `VARCHAR(32) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 角色编码 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |

UQ `(code)`；CHECK `code IN ('ADMIN','UPLOADER','REVIEWER')`。

## 9. `iam_user_role`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `user_id` | `BIGINT` | 否 | 无 | FK → iam_user.id，UQ | 持有角色的用户 |
| `role_id` | `BIGINT` | 否 | 无 | FK → iam_role.id，UQ | 分配的角色 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |

UQ `(user_id,role_id)`；IX `(role_id,user_id)`。

## 10. `question_type`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `code` | `VARCHAR(32) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 作答形式编码 |
| `name` | `VARCHAR(100)` | 否 | 无 | — | 显示名称 |
| `sort_order` | `INT UNSIGNED` | 否 | 0 | — | 显示顺序 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(code)`；CHECK `is_active IN (0,1)`。初始化编码见业务规则，编码及其答案语义由 Service 固定。

## 11. `school`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `name` | `VARCHAR(200)` | 否 | 无 | — | 学校名称 |
| `is_active` | `TINYINT` | 否 | 1 | — | 启用标记 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

IX `(name)`；CHECK `is_active IN (0,1)`。学校名称可以同名，来源通过学校 ID 标识。

## 12. `question`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `created_by` | `BIGINT` | 否 | 无 | FK → iam_user.id | 创建人 |
| `current_version_id` | `BIGINT` | 是 | NULL | FK C1 | 当前发布版本 |
| `latest_version_id` | `BIGINT` | 是 | NULL | FK C2 | 最新创建版本 |
| `is_deleted` | `TINYINT` | 否 | 0 | — | 逻辑删除标记 |
| `deleted_at` | `DATETIME(6)` | 是 | NULL | — | 删除时间 |
| `deleted_by` | `BIGINT` | 是 | NULL | FK → iam_user.id | 删除操作人 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

C1 `(id,current_version_id)`、C2 `(id,latest_version_id)` 均引用 `question_version(question_id,id)`；分别显式建同序 IX。另建 IX `(created_by)`、`(deleted_by)`、`(is_deleted,current_version_id)`。CHECK `(is_deleted = 0 AND deleted_at IS NULL AND deleted_by IS NULL) OR (is_deleted = 1 AND deleted_at IS NOT NULL AND deleted_by IS NOT NULL)`。

## 13. `question_version`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `question_id` | `BIGINT` | 否 | 无 | FK → question.id，UQ1、UQ2、UQ3 | 题目归属 |
| `version_no` | `INT UNSIGNED` | 否 | 无 | UQ2 | 从 1 开始的题内版本号 |
| `status` | `VARCHAR(12) COLLATE utf8mb4_0900_bin` | 否 | DRAFT | — | 审核状态 |
| `pending_slot` | `TINYINT` | 是 | 生成列，无显式默认 | UQ3 | PENDING 为 1，其余为 NULL |
| `stage_id` | `BIGINT` | 否 | 无 | FK G1 | 与主题型路径一致的学段 |
| `subject_id` | `BIGINT` | 否 | 无 | FK → subject.id | 与主题型路径一致的科目 |
| `primary_category_id` | `BIGINT` | 否 | 无 | FK → question_category.id | 主题型，直接父级为版本指定的知识点 |
| `min_grade_id` | `BIGINT` | 否 | 无 | FK G1 | 最低适用年级 |
| `question_type_id` | `BIGINT` | 否 | 无 | FK → question_type.id | 作答形式 |
| `school_id` | `BIGINT` | 是 | NULL | FK → school.id | 来源学校 |
| `source_year` | `SMALLINT UNSIGNED` | 是 | NULL | — | 四位来源年份 |
| `difficulty` | `DECIMAL(4,3)` | 否 | 无 | — | 教育测量难度系数 P |
| `content` | `JSON` | 否 | 无 | — | 题干文档 |
| `answer` | `JSON` | 是 | NULL | — | 非选择题参考答案 |
| `analysis` | `JSON` | 是 | NULL | — | 解析文档 |
| `content_text` | `MEDIUMTEXT` | 否 | 无 | — | 服务端从题干提取的检索文本，排除原始 LaTeX，用于 ngram FULLTEXT |
| `content_version` | `SMALLINT UNSIGNED` | 否 | 1 | — | 该版本所有文档的结构版本，V1 含节点与 marks 白名单 |
| `created_by` | `BIGINT` | 否 | 无 | FK → iam_user.id | 版本创建人 |
| `submitted_at` | `DATETIME(6)` | 是 | NULL | — | 首次提交时间 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ1 `(question_id,id)`、UQ2 `(question_id,version_no)`、UQ3 `(question_id,pending_slot)`。`pending_slot` 为 VIRTUAL，表达式 `CASE WHEN status = 'PENDING' THEN 1 ELSE NULL END`。G1 `(min_grade_id,stage_id)` → `grade(id,stage_id)`，同序 IX。其他 IX `(subject_id,stage_id,min_grade_id)`、`(primary_category_id)`、`(question_type_id)`、`(school_id)`、`(created_by)`、`(status,submitted_at,id)`；FULLTEXT `(content_text)` 使用 `ngram`。CHECK `version_no > 0`、`content_version > 0`、`difficulty BETWEEN 0 AND 1`、`source_year IS NULL OR source_year BETWEEN 1000 AND 9999`、`status IN ('DRAFT','PENDING','APPROVED','REJECTED')`、`(status = 'DRAFT' AND submitted_at IS NULL) OR (status <> 'DRAFT' AND submitted_at IS NOT NULL)`。

## 14. `question_option`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `question_version_id` | `BIGINT` | 否 | 无 | FK → question_version.id，UQ1、UQ2 | 选项所属版本 |
| `position` | `SMALLINT UNSIGNED` | 否 | 无 | UQ2 | 从 1 开始的显示位置 |
| `content` | `JSON` | 否 | 无 | — | 选项文档，继承版本的文档结构版本 |
| `is_correct` | `TINYINT` | 否 | 0 | — | 是否为正确选项 |

UQ1 `(question_version_id,id)`、UQ2 `(question_version_id,position)`；CHECK `position > 0`、`is_correct IN (0,1)`。

## 15. `question_secondary_category`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `question_version_id` | `BIGINT` | 否 | 无 | FK → question_version.id，UQ | 题目版本 |
| `category_id` | `BIGINT` | 否 | 无 | FK → question_category.id，UQ | 副题型 |

UQ `(question_version_id,category_id)`；IX `(category_id,question_version_id)`。

## 16. `question_review`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `question_version_id` | `BIGINT` | 否 | 无 | FK → question_version.id，UQ | 被审核版本 |
| `reviewed_by` | `BIGINT` | 否 | 无 | FK → iam_user.id | 审核人 |
| `decision` | `VARCHAR(12) COLLATE utf8mb4_0900_bin` | 否 | 无 | — | 终审结果 |
| `comment` | `TEXT` | 是 | NULL | — | 审核意见 |
| `reviewed_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 审核时间 |

UQ `(question_version_id)`；IX `(reviewed_by,reviewed_at)`；CHECK `decision IN ('APPROVED','REJECTED')`。

## 17. `file_resource`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `storage_key` | `VARCHAR(512) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 独立存储中的不可复用对象键 |
| `original_name` | `VARCHAR(255)` | 否 | 无 | — | 上传文件原名 |
| `media_type` | `VARCHAR(100)` | 否 | 无 | — | 检测得到的媒体类型 |
| `size_bytes` | `BIGINT UNSIGNED` | 否 | 无 | — | 字节数 |
| `storage_status` | `VARCHAR(16) COLLATE utf8mb4_0900_bin` | 否 | AVAILABLE | — | 可关联或待清理状态 |
| `uploaded_by` | `BIGINT` | 否 | 无 | FK → iam_user.id | 上传人 |
| `created_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6) | — | 创建时间 |
| `updated_at` | `DATETIME(6)` | 否 | CURRENT_TIMESTAMP(6)，更新时自动刷新 | — | 最后更新时间 |

UQ `(storage_key)`；IX `(uploaded_by)`、`(storage_status,updated_at)`；CHECK `size_bytes > 0`、`storage_status IN ('AVAILABLE','DELETE_PENDING')`。

## 18. `question_version_resource`

| 字段 | MySQL 类型 | 可为 NULL | 默认值 | 键约束 | 含义 |
| --- | --- | --- | --- | --- | --- |
| `id` | `BIGINT` | 否 | 自增 | PK | 主键 |
| `question_version_id` | `BIGINT` | 否 | 无 | FK → question_version.id，FK R1，UQ | 使用该资源的版本 |
| `file_resource_id` | `BIGINT` | 否 | 无 | FK → file_resource.id，UQ | 引用的资源 |
| `document_type` | `VARCHAR(8) COLLATE utf8mb4_0900_bin` | 否 | 无 | UQ | 文档位置 |
| `option_id` | `BIGINT` | 是 | NULL | FK R1 | OPTION 文档所属选项 |
| `option_scope` | `BIGINT` | 否 | 生成列，无显式默认 | UQ | 去重用选项范围 |

R1 `(question_version_id,option_id)` → `question_option(question_version_id,id)`，同序 IX。`option_scope` 为 VIRTUAL NOT NULL，表达式 `COALESCE(option_id,0)`，0 保留给非选项文档，选项使用数据库生成的正 ID。UQ `(question_version_id,document_type,option_scope,file_resource_id)`；IX `(file_resource_id)`。CHECK `(document_type = 'OPTION' AND option_id IS NOT NULL AND option_id > 0) OR (document_type IN ('CONTENT','ANSWER','ANALYSIS') AND option_id IS NULL)`。

## Java Service 事务校验

- 在父行锁内分配分类序号，保证完整编码与父链一致，保护分类父级、编码及年级归属不可变。分类初始化须校验科目映射、子编码与计数器。Service 管理停用和历史保留。
- 统一校验版本分类路径。主题型须属于版本指定的知识点，版本通过主题型的直接父级持久化该关系。校验版本学段和科目与主题型路径一致。副题型可跨板块和知识点，须同学段同科目且与主题型不同。复合外键 G1 保证最低年级和版本学段匹配。
- 同一题目允许多个 DRAFT，数据库限制最多一个 PENDING。Service 在题目锁内只允许 latest_version_id 指向的 DRAFT 提交，复用过时草稿须复制为新版本。Service 校验状态和指针切换、提交后数据冻结、审核及逻辑删除权限、公开查询条件。审核记录仅新增和查询，应用数据库账号尽可能限制该表的 UPDATE 和 DELETE。
- 按 V1 节点与 marks 白名单校验文档，禁止任意 HTML、CSS 和嵌套表格。校验答案和选项数量及正确项计数、按文档提取的图片与关联行完全一致，处理存储对象与数据库状态的一致性。

完整流程见 [业务规则](business-rules.md)，外键逐条关系见 [ER 模型](er-model.md)。
