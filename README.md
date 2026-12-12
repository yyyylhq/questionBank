# 智能题库管理系统

智能题库管理系统面向教师和管理员，采用统一公共题库，适用于各学科。项目规划支持题目录入与管理、分类管理、题目审核、用户与角色权限管理以及题库数据统计。第一阶段聚焦题库管理和审核流程。

题目按「板块 → 知识点 → 题型」分类。每道题关联一个主题型，可关联多个副题型。系统设有管理员（`ADMIN`）、上传人员（`UPLOADER`）和审核人员（`REVIEWER`）三个角色。审核记录保留审核人员、时间和意见。

## 技术栈

- 前端使用 Vue 3、TypeScript、Vite、Vue Router、Pinia、Element Plus 和 Axios，使用 Vitest 进行单元测试。
- 后端使用 Java 25、Spring Boot、Spring Security、JWT 和 MyBatis-Plus，采用模块化单体架构。
- 数据库使用 MySQL 8。前端使用 npm 构建，后端使用 Maven 构建。

## 项目目录

| 路径 | 用途 |
| --- | --- |
| `frontend/` | 前端工程 |
| `backend/` | 后端工程 |
| `database/` | [MySQL 8.4 第一阶段设计、迁移和验证](database/README.md) |
| `docs/` | 业务规则与设计文档 |
| `AGENTS.md` | 项目业务规则与开发规范 |

## 本地开发环境

- 使用 Git 管理版本。
- 前端使用 npm 管理依赖。Node.js 版本要求为 `^22.13.0 || >=24.0.0`。
- 后端需要 JDK 25。Maven Wrapper 固定使用 Maven 3.9.16，可在 `backend/` 运行 `./mvnw -version` 检查 Maven 与 JVM。
- 数据库相关开发使用现有的 MySQL 8.4 实例，开发 JDBC 地址默认为 `jdbc:mysql://127.0.0.1:3306/question_bank`。

## 本地启动

### 前端

前端已实现登录、个人中心、密码修改和管理员用户管理。访问令牌仅保存在当前页面的内存中，刷新或关闭页面后需要重新登录。带令牌的请求收到 401 时回到登录页，403 仅提示权限不足。

在仓库根目录运行以下命令，按锁文件安装依赖并启动 Vite 开发服务器。

```sh
cd frontend
npm ci
npm run dev
```

本地开发默认通过 Vite 将 `/api` 代理到 `http://127.0.0.1:8080`。启动后端并配置 JWT 签名密钥后，使用已有 IAM 账号登录。生产部署默认由站点同源转发 `/api`，可通过 `VITE_API_BASE_URL` 设置其他 API 前缀。

在 `frontend/` 目录中运行以下命令，完成类型检查、代码检查、格式检查、单元测试和生产构建。

```sh
npm run type-check
npm run lint
npm run format:check
npm run test
npm run build
```

### 后端

在开发环境中，使用 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME` 和 `SPRING_DATASOURCE_PASSWORD` 配置数据库。以下命令从项目外的 Docker 环境文件加载应用账号，从仓库根目录启动后端。

```sh
cd backend
(
    . "$HOME/.config/question-bank/mysql.env"
    export SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3306/question_bank
    export SPRING_DATASOURCE_USERNAME="$MYSQL_USER"
    export SPRING_DATASOURCE_PASSWORD="$MYSQL_PASSWORD"
    SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
)
```

`dev` 仅监听本机，应用账号连接已初始化的 MySQL，并启用 Mapper 的 DEBUG SQL 日志。连接池使用 UTC 会话时区，Spring SQL 自动初始化关闭。Swagger UI 地址为 `http://127.0.0.1:8080/swagger-ui.html`。未配置验签公钥时，受保护的接口返回 401。

数据库访问使用 MyBatis-Plus Boot 4 Starter 和同版本的分页模块。字段采用下划线到驼峰映射，自增 BIGINT 主键使用 `Long`，DATETIME 使用 `LocalDateTime`。题干、答案、解析和选项 JSON 可使用 `JsonNode` 与 `JsonDocumentTypeHandler`。后续实体使用显式 TypeHandler 和结果映射，例如 `@TableName(autoResultMap = true)` 配合 `@TableField(typeHandler = JsonDocumentTypeHandler.class, jdbcType = JdbcType.VARCHAR)`。Java `null` 表示 SQL NULL，`NullNode` 表示 JSON null。

逻辑删除仅适用于 `question` 主表。后续题目 Mapper 应显式过滤 `is_deleted = 0`，并由专用更新同时写入 `is_deleted`、`deleted_at` 和 `deleted_by`。当前没有注册全局逻辑删除字段。学段、年级、角色、历史版本、选项、副题型、审核记录、资源及其他表均不启用通用逻辑删除。

在 `backend/` 运行 `./mvnw clean test` 或 `./mvnw verify` 可执行离线单元测试。加载上述数据库环境变量后，使用 `./mvnw -Pmysql-it verify` 追加真实 MySQL 集成测试。集成测试查询种子数据，并用 `SELECT CAST(? AS JSON)` 验证 JDBC JSON 读写绑定，无需写入测试行。

`prod` 默认关闭 Swagger UI 和 OpenAPI 文档。通过 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME` 和 `SPRING_DATASOURCE_PASSWORD` 注入 MySQL 8.4 连接配置。使用 `JWT_PUBLIC_KEY` 指向外部 X.509 PEM 公钥，例如 `file:/run/secrets/jwt-public.pem`。需要签发时，通过 `JWT_PRIVATE_KEY` 注入对应的 PKCS#8 PEM 私钥路径。可用 `JWT_ISSUER` 和 `JWT_AUDIENCE` 配置签发方和受众。私钥应保存在仓库外。

### IAM API

所有接口使用统一响应 `{code, message, data}`。除登录外，使用 `Authorization: Bearer <accessToken>`。管理员可以同时拥有上传和审核角色，`@CanReviewQuestions` 允许 ADMIN 和 REVIEWER 进入后续审核模块。管理员可审核自己上传的题目。

| 接口 | 权限和请求 |
| --- | --- |
| `POST /api/auth/login` | 公开，提交 `username`、`password`，返回 RSA 签名的访问令牌和用户资料 |
| `GET /api/auth/me` | 已认证，返回本人资料和当前角色 |
| `GET /api/auth/me/permissions` | 已认证，返回本人有效学段科目授权、管理员标志和审核限制 |
| `POST /api/auth/change-password` | 已认证，提交 `currentPassword`、`newPassword` |
| `GET /api/users?page=1&size=20` | ADMIN，分页查询，最大每页 100 条 |
| `GET /api/users/{id}` | ADMIN，查询用户资料 |
| `POST /api/users` | ADMIN，提交 `username`、`displayName`、`password`、`roleIds` |
| `PUT /api/users/{id}` | ADMIN，提交 `username`、`displayName` |
| `PATCH /api/users/{id}/status` | ADMIN，提交 `active` |
| `GET /api/users/{id}/roles` | ADMIN，查询用户当前角色 |
| `PUT /api/users/{id}/roles` | ADMIN，以 `roleIds` 替换该用户的角色集合，重复 ID 合并，空数组撤销全部关联 |
| `GET /api/roles` | ADMIN，读取数据库预置角色 |
| `GET /api/users/{id}/subject-scopes`、`PUT /api/users/{id}/subject-scopes` | ADMIN，读取或整体替换上传、审核科目 ID 数组，格式为 `{"upload":[],"review":[]}` |
| `GET /api/questions/upload-subjects` | 查询当前账号可上传的科目 ID |

V3 库需先执行 [V4 授权迁移](database/migrations/V4__user_subject_scope.sql)。管理员在「用户管理 → 授权范围」按学段勾选科目。每个科目只属于一个学段，同名科目分别授权。上传和审核权限独立，空范围默认禁止操作，新科目不会自动授权。撤销角色时同时清除对应范围。管理员不受限制。

上传权限覆盖草稿创建、修改、复制及提交。授权收回后，本人已有题目仍能查看。审核权限覆盖队列、待审详情、配图、审核操作和审核记录，并与部署配置叠加生效。公共题库阅读权限保持不变。

新密码至少 12 个字符，包含字母和数字或符号，最多 72 个 UTF-8 字节。密码使用 BCrypt 存储。登录签发 15 分钟访问令牌，`sub` 为用户 ID。受保护请求在验签及检查有效期和签发方后，还会验证 audience 并查询当前账号与角色。停用账号返回 401，缺少相应角色返回 403。

登录需要配置项目外的 `JWT_PUBLIC_KEY` 和 `JWT_PRIVATE_KEY`。开发配置可在签名密钥缺席时启动，认证成功后签发阶段会返回 503。部署前由受控流程在现有 IAM 表中创建首个管理员。应用没有默认账号、密码或私钥。

IAM 集成测试与数据访问测试同用 `./mvnw -Pmysql-it verify`。测试用 RSA 密钥和用户夹具临时生成，测试事务回滚，角色预置记录只读。

### 五级分类 API

以下路径以 `/api/taxonomy` 为前缀。ADMIN 可以读写分类。UPLOADER 和 REVIEWER 仅能查看授权科目下已启用的分类，并在范围内新增板块、知识点和题型。双角色账号使用上传和审核授权的并集，未授权时列表为空。公共题库通过 `GET /api/question-bank/classification-paths` 获取已发布题目使用的主副题型路径。编辑和启停操作仍仅供管理员使用。升级已有 V1 数据库时先执行 `database/migrations/V2__custom_taxonomy.sql`。

| 方法及路径 | 功能 |
| --- | --- |
| `GET /stages` | 查询学段 |
| `GET /stages/{stageId}/subjects` | 查询指定学段的科目 |
| `GET /sections` | 板块分页，可选 `subjectId`，默认 `page=1&size=20` |
| `GET /subjects/{subjectId}/sections` | 查询科目下的板块 |
| `GET /sections/{sectionId}/points` | 查询板块下的知识点 |
| `GET /points/{pointId}/categories` | 查询知识点下的题型 |
| `GET /tree` | 查询五级树，可选 `stageId`、`subjectId`、`active` |
| `POST /stages` | 管理员创建学段 |
| `POST /stages/{stageId}/subjects` | 管理员创建科目，需另传全库唯一、区分大小写的 `code`（1 至 16 位英文字母或数字） |
| `DELETE /stages/{id}`、`DELETE /subjects/{id}`、`DELETE /sections/{id}` | 管理员删除空学段、空科目、空板块，有引用时返回 409 |
| `POST /subjects/{subjectId}/sections` | 创建板块 |
| `POST /sections/{sectionId}/points` | 创建知识点 |
| `POST /points/{pointId}/categories` | 创建题型 |
| `PUT /sections/{id}`、`PUT /points/{id}`、`PUT /categories/{id}` | 修改名称或排序 |
| `PATCH /sections/{id}/status`、`PATCH /points/{id}/status`、`PATCH /categories/{id}/status` | 启用或停用，提交 `{"active":true}` 或 `{"active":false}` |

新增和修改请求接收 `name` 和可选的 `sortOrder`。父级由创建路径确定。板块、知识点及题型由系统在同一事务锁定父节点，读取并递增 `next_child_no`，例如生成 `A-0-0-0`。

管理员读取时可以省略 `active` 查看全部状态。树查询 `active=true` 返回完整启用路径，`active=false` 返回停用分支和定位所需的祖先。普通角色请求查看停用项时返回 403。分类树按层批量读取，每次最多五条查询。

父分类存在启用的子分类时，当前停用请求返回 409，需从叶节点向上操作。重新启用分类前要求其祖先均已启用。停用保留题目的主副题型引用和历史数据。已发布题目的展示及审核策略仍以业务规则待确认项为准。

前端分类管理位于 `/taxonomy`。选择学段后可进一步按科目缩小范围，管理员还可以筛选停用分支。详情中的子分类数量按当前筛选结果计算。新增操作以左侧选中的分类为父级，科目编码由管理员填写，其余编码由后端生成。分类接口当前未提供创建或修改时间，因此页面仅展示接口返回的详情字段。

### 题目内容编辑器

通过「我的题目」新建或编辑草稿。题干、答案和解析采用 Tiptap 文档，图片节点使用资源 ID。通过「保存草稿」手动保存。

- 公式节点保存原始 `attrs.latex`。点击已有公式可查看和编辑源码。工具栏的表格按钮插入 3×3 表格，随后可增删行列、合并拆分和调整列宽。
- 剪贴板 HTML 按白名单重建，保留可读文字、支持的格式以及合法的合并跨度。嵌套表格降为文字，无法形成有效网格的表格降为段落。模拟的 Excel 和 Word 片段见 `frontend/src/components/editor/officeFixtures.ts`。

本次使用独立的两行测试工作簿和测试文档，从 macOS Excel 16.115.2、Word 16.115.3 提取原生剪贴板 HTML，再送入 Chrome 编辑器的粘贴事件。Excel 样本保留两行两列跨度，Word 样本保留两列跨度。其他 Office 版本或复杂版式仍需单独验证。

## V1 题目录入与审核工作台

待审详情按版本展示内容、主副题型完整路径与编码、学段、科目、最低适用年级、作答形式、难度、来源及创建和提交记录。历史审核信息遵循审核记录权限，管理员可查看该题过往审核，普通审核员仅可查看授权范围内本人作出的审核。审核页面的时间按北京时间显示。

个人中心提供只读权限清单，按模块显示授权状态、可用操作和科目。管理员拥有全部范围，普通用户可点击「刷新权限」同步角色与授权。


[V1 实施计划](docs/v1-implementation-plan.md)记录数据库字段、API 和待决权限。开发环境的图片文件目录由 `QUESTION_BANK_IMAGES_DIRECTORY` 指定，使用项目外的专用持久目录。前端通过现有登录会话上传和读取图片，JSON 只保存资源 ID。未引用资源在 24 小时宽限期后可通过管理员清理接口回收。已被历史版本或逻辑删除题目引用的文件继续保留。当前采用手动触发清理，可查询候选和重试 `DELETE_PENDING`。

「我的题目」在当前页显示每道题的最新版本。管理员查看全部，上传人员仅查看本人上传的题目。列表支持按状态及关键词筛选，查看、编辑和新建在弹窗内完成。GET /api/questions 省略 page 时返回全部可见摘要，传入 page 时每页返回至多 30 条。ADMIN 和 UPLOADER 可以创建草稿。新建和编辑题目时，点击「保存草稿」才会保存当前修改。未保存时关闭弹窗会提示确认，提交审核前须先保存。新建题目以前先通过分类管理配置正式学段下的科目、板块、知识点和题型。存储模式沿用 V1 文档白名单，支持文本、公式、图片及普通和合并表格。版本提交后可复制为新草稿。历史界面保留版本状态和终审记录。管理员可从审核工作台审核自己或其他用户的待审版本。普通审核员还需具备对应学段科目的授权。

「公共题库」提供当前已发布版、筛选和全文搜索。中文多字走 MySQL ngram 单表索引，单字用题干文本包含匹配补足默认分词配置的召回。单字路径需要在大数据量下评估性能。审核状态筛选在「我的题目」应用于每题最新版本。管理员统计读取现有题目、版本及审核表，近期操作覆盖这些表中有可追溯时间的业务事件。

升级 V2 库时执行 `database/migrations/V3__review_submitter.sql`。待审核列表默认按提交时间倒序显示所有可审核版本，传入 page 仍可分页。旧版本的提交人显示为未记录。

普通审核员的部署范围通过 `QUESTION_BANK_REVIEW_REVIEWER_SCOPE` 配置，本地 dev 默认 `BANK_EXCEPT_OWN`，生产默认 `UNCONFIGURED`。全库审核可选 `BANK_EXCEPT_OWN` 或 `BANK_INCLUDING_OWN`。
