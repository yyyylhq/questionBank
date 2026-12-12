# 第一阶段数据库设计与迁移

目标数据库为 MySQL 8.4 LTS，使用 InnoDB、`utf8mb4`、`utf8mb4_0900_ai_ci` 和 DYNAMIC 行格式。分类编码和状态等标识列使用区分大小写的排序规则。使用严格 SQL 模式、UTC 会话时区，并保持外键检查开启。

| 模块 | 表数 |
| --- | ---: |
| 分类 | 6 |
| IAM 用户与角色 | 3 |
| 题库 | 7 |
| 资源 | 2 |
| 合计 | 18 |

- [ER 模型与设计审计](docs/er-model.md)
- [数据字典](docs/data-dictionary.md)
- [业务规则与待确认事项](docs/business-rules.md)

## 执行顺序与初始化

按版本顺序执行迁移。已有 V1 库先执行一次 [V2__custom_taxonomy.sql](migrations/V2__custom_taxonomy.sql)，支持自定义学段和手填科目编码。新库先执行 [V1__init_schema.sql](migrations/V1__init_schema.sql)，再执行 V2。所有 V2 库接着执行一次 [V3__review_submitter.sql](migrations/V3__review_submitter.sql)，记录实际提交人，历史数据保持为空。V3 库接着执行 [V4__user_subject_scope.sql](migrations/V4__user_subject_scope.sql)。迁移不预设授权，由管理员在用户管理中配置。V1 脚本先创建基础表与依赖表，全部表就绪后添加 `question` 指向 `question_version` 的两个复合外键，最后在一个事务内初始化基础数据。

脚本仅适用于首次初始化。它要求显式选中空数据库，执行时禁止使用客户端的 `--force`。MySQL DDL 会隐式提交。如中途失败，检查已应用到哪一条语句，验证时改用新的空测试库。该文件没有更新现有种子数据的路径，管理员后续修改的名称和排序由原数据保留。

种子包含 2 个学段、6 个年级、3 个 IAM 角色和 10 种作答形式。科目编码映射待确认，因此 V1 不写入科目或下级分类。首个管理员通过后续受控的账号初始化流程创建。已执行的迁移保留原文，后续迁移追加递增版本号，命名形式为 `V<版本号>__<snake_case_description>.sql`。

## 在独立测试库验证

使用本机 MySQL 8.4 服务及 `mysql` 客户端，从仓库根目录执行。将 `local_admin` 替换为有测试库创建权限的本机账号。先核对服务端版本、SQL 模式、外键开关和 ngram 配置。

```sh
mysql --protocol=SOCKET -u local_admin -p -e "SELECT VERSION(), @@SESSION.sql_mode, @@SESSION.foreign_key_checks, @@GLOBAL.ngram_token_size"
```

确认版本为 8.4.x 后，选择一个从未使用过的测试库名。以下命令用 `&&` 保证上一步成功后才继续。测试账号需要目标测试库的 DDL、DML、CREATE ROUTINE 和 EXECUTE 权限。

```sh
mysql --protocol=SOCKET -u local_admin -p -e 'CREATE DATABASE qb_v1_test_001 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci' &&
mysql --protocol=SOCKET -u local_admin -p --default-character-set=utf8mb4 qb_v1_test_001 < database/migrations/V1__init_schema.sql &&
mysql --protocol=SOCKET -u local_admin -p --default-character-set=utf8mb4 qb_v1_test_001 < database/tests/verify_v1.sql
```

[verify_v1.sql](tests/verify_v1.sql)核对 18 张表、137 个字段、27 个外键、25 个启用的 CHECK、索引和种子数据。脚本验证两种生成列，区分预期拒绝的 MySQL 错误，覆盖待审核冲突、跨题指针、跨学段年级、跨版本选项图片、图片文档类型、资源去重和副题型去重。全文测试使用已提交的中文样本，在布尔模式下查询短语并输出单字匹配分值与实际 `ngram_token_size`。脚本会在测试库留下验证过程与测试数据，每次验证使用新的独立测试库。

`ngram_token_size` 是服务端启动参数。单字测试记录实际分值，短语测试要求命中。可用 `SHOW CREATE TABLE question_version` 核对索引使用 ngram 解析器。原始 LaTeX 由后续 Service 在生成 `content_text` 时跳过。参见 [MySQL 8.4 ngram 全文解析器](https://dev.mysql.com/doc/refman/8.4/en/fulltext-search-ngram.html)。

## Docker 实测记录

### 首次迁移失败

容器 `question-bank-mysql` 运行正常且健康。MySQL 服务端版本为 8.4.13，`ngram_token_size=2`。使用 `question_bank` 专用账号确认同名测试库初始无表、无存储过程，然后通过 `docker compose exec -T mysql` 将原始 V1 脚本送入容器内的 MySQL 客户端。认证使用容器已有的密码环境变量。

迁移失败，MySQL 返回 `ERROR 1064 (42000) at line 276`。第 276 行开始创建 `file_resource`，第 282 行将字符串默认值写为 `DEFAULT AVAILABLE`。最小修正建议是改为 `DEFAULT 'AVAILABLE'`，与数据字典的默认值一致。恢复时已应用这一处修正。

| 实测项目 | 迁移中止后的数量 |
| --- | ---: |
| 表 | 16 |
| 字段 | 122 |
| 外键 | 21 |
| 已启用的 CHECK | 22 |
| PRIMARY 索引 | 16 |
| UNIQUE 二级索引 | 20 |
| 普通索引 | 21 |
| FULLTEXT 索引 | 1 |
| 种子行 | 0 |

首次迁移未执行 `file_resource`、`question_version_resource`、题目指向版本的两个外键及种子初始化。MySQL 保留了此前成功创建的 DDL 对象。

### 恢复与迁移结果

核对容器 `question-bank-mysql`、MySQL 8.4.13、库名及部分迁移元数据后，逐表确认原有 16 张表全部为空。经授权，仅删除并重建 `question_bank`，保留容器、`question-bank-mysql-data` 卷和账号。使用 `question_bank` 专用账号重新执行 V1，成功创建 18 张表、137 个字段、27 个外键和 25 个已启用的 CHECK。

实测共有 66 个索引，按索引首列去重后为 18 个 PRIMARY、22 个 UNIQUE 二级索引、25 个普通索引和 1 个 ngram FULLTEXT。逐项核对了 27 个外键的子列、父表、父列及列序，包含两个版本指针、最低年级和选项图片这四个复合外键。实测 `storage_status` 默认值为 `AVAILABLE`。21 条种子数据核对正确，含 2 个学段、6 个年级、3 个角色和 10 种作答形式。

### 专用测试库验证结果

原脚本限定 `qb_v1_test_*` 且会提交夹具。本次用 [V1__constraint_tests.sql](tests/V1__constraint_tests.sql) 在 `question_bank` 执行原有用例和补充用例，按主键清理已提交的检索夹具。以下命令从仓库根目录执行，认证使用容器已有环境变量。

```sh
docker compose exec -T mysql sh -ec '
    test "$MYSQL_DATABASE" = question_bank
    test "$MYSQL_USER" = question_bank
    MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --protocol=TCP -h127.0.0.1 \
        -u"$MYSQL_USER" --database=question_bank --default-character-set=utf8mb4 --batch
' < database/tests/V1__constraint_tests.sql
```

| 用例 | 实测结果 |
| --- | --- |
| 同题当前版本与最新版本指针 | 均可保存 |
| 跨题当前版本与最新版本指针 | 均拒绝，错误 1452 |
| 同题多个 DRAFT 与第二个 PENDING | 两条 DRAFT 可并存，第二个 PENDING 拒绝，错误 1062 |
| 合法最低年级与双向跨学段年级 | 同学段关联可保存，跨学段关联均拒绝，错误 1452 |
| 图片和选项 | 合法关联可保存，跨版本选项拒绝，错误 1452。非 OPTION 带选项和 OPTION 缺选项均拒绝，错误 3819。重复 CONTENT 图片关联拒绝，错误 1062 |
| 副题型 | 合法关联可保存，重复关联拒绝，错误 1062 |
| 难度与来源年份 | 难度 `-0.001`、`1.001` 及年份 `999` 均拒绝，错误 3819 |
| 中文多字短语 `星河远航朗读理解练习题` | 命中，分值约 0.49217 |
| 中文单字 `星` | 未命中，分值 0 |
| 普通文字 `orchard` | 命中，分值约 0.14765 |

实测 `ngram_token_size=2`，单字召回仍待评估。验证后复核 21 条种子数据完整，其余 14 张表无记录，验证过程已移除。跨科目及跨学段的副题型规则属于 Java Service 校验，未作为数据库测试执行。
