# 智能题库管理系统 V1 实施计划

基线采用现有 MySQL 8.4 V1、审计结论与仓库实现。保留 IAM、五级分类和独立编辑器。数据库结构变更须另行批准。 [数据模型审计](question-data-model-audit.md) · [业务规则](../database/docs/business-rules.md)

| 模块 | 仓库现状 | 实施与验收范围 | 依赖 |
| --- | --- | --- | --- |
| IAM | 前后端已实现 | 登录、首个管理员、人员创建、角色替换、停用及会话失效回归 | MySQL |
| 分类 | 前后端已实现 | 五级树、编码并发、状态变化和权限回归 | IAM |
| 图片 | 编辑器为本地原型 | 上传、鉴权读写、下载、引用校验、回收与失败重试 | IAM、文件存储 |
| 录入 | 题目页面与业务接口待建 | 创建、编辑、自动保存、自己的题目、复制、放弃及详情 | 分类、图片、JSON 契约 |
| 版本 | V1 表和约束已定义 | 多草稿、版本快照复制与比较、提交冻结、指针维护 | 录入 |
| 审核 | 审核权限注解已存在 | 待审列表、详情、通过、驳回与历史，事务回归 | 版本、IAM |
| 题库 | ngram 索引已存在 | 当前发布版本、分页、分类和来源等筛选、状态视图、全文搜索及版本详情 | 审核、分类 |
| 统计 | 无业务实现 | 按学段、科目、年级、题型、状态汇总，上传与审核数量、近期操作 | 题库、审核 |
| 联动验收 | IAM 与分类已有既往记录 | 用真实浏览器、MySQL 与隔离数据走通上传、录入、双草稿、驳回、发布、检索和统计 | 全部 |

## 字段映射

| 输入或输出 | V1 映射 |
| --- | --- |
| 题目身份与指针 | `question.id/created_by/current_version_id/latest_version_id/is_deleted` |
| 学段、科目、板块、知识点 | 主题型沿 `question_category → knowledge_point → knowledge_section → subject → education_stage` 追溯，版本保存 `stage_id/subject_id` |
| 主题型、副题型 | `question_version.primary_category_id`、`question_secondary_category.category_id` |
| 年级、年份、学校、难度、作答形式 | `min_grade_id/source_year/school_id/difficulty/question_type_id`。搜索年级使用 `grade.level_order` 下限并应用学段科目筛选 |
| 题干、答案、解析、结构版本、索引文本 | `content/answer/analysis/content_version/content_text`。原始 LaTeX 留在 JSON，索引文本由服务端生成 |
| 选项 | `question_option.position/content/is_correct`，选择题答案列使用 SQL NULL |
| 版本、审核 | `question_version.version_no/status/submitted_at/updated_at`，`question_review.decision/comment/reviewed_by/reviewed_at` |
| 文件 | `file_resource.storage_key/media_type/size_bytes/storage_status/uploaded_by`，`question_version_resource.file_resource_id/document_type/option_id` |

## API 清单

| 状态 | 路径和用途 |
| --- | --- |
| 现有 | `POST /api/auth/login`、`GET /api/auth/me`、`POST /api/auth/change-password`、`GET/POST /api/users`、`GET/PUT /api/users/{id}`、`PATCH /api/users/{id}/status`、`GET/PUT /api/users/{id}/roles`、`GET /api/roles` |
| 现有 | `GET /api/taxonomy/tree`、学段列表、分层查询和创建接口，以及板块、知识点、题型的修改和状态接口 |
| 实施中 | `POST /api/files/images`、`GET /api/files/{id}`，通过 Axios 获取授权图片 |
| 计划 | `GET /api/questions/lookups`、`GET/POST /api/questions`、`GET /api/questions/{id}/versions`、`GET/PUT /api/questions/{id}/versions/{versionId}`，提供录入元数据、我的题目、草稿和版本详情 |
| 计划 | `POST /api/questions/{id}/drafts`、`POST /api/questions/{id}/versions/{versionId}/submit`，复制快照及提交最新版本 |
| 计划 | `GET /api/reviews/pending`、`POST /api/questions/{id}/versions/{versionId}/review`，审核详情复用版本接口，审核记录随授权历史查询 |
| 计划 | `GET /api/question-bank` 及详情接口、`GET /api/statistics` |

## 尚未冻结的决策

- 建议初次入库前要求 V1 非空元数据齐备。页面先允许编辑，首次显式保存后启动服务端自动保存。用精确到微秒的 `updated_at` 检查并发编辑，以冲突响应保护其他会话的变更。
- 放弃草稿需要确认能否物理删除从未提交的草稿、最新指针回退方式以及版本号是否允许复用。如果必须保留取消状态或独立版本号高水位，再评估 V2。
- 建议生产编辑器采用现有 V1 白名单。额外排版、图片布局和完全由 rowspan 覆盖的行待批准文档契约，草稿保存错误应定位到字段。
- 建议图片上传面向 ADMIN 和 UPLOADER。开发文件存储应由部署提供独立目录配置。建议生产明确存储与访问权限、5 MiB 单张初始限制，以及可配置的回收期限；启用自动回收前验证宽限期及并发锁。
- 审核员可审核的题目范围、审核员能否自审和驳回意见是否必填待确认。管理员自审规则保留。
- 学校及年份、解析必填性、年份业务边界、超三位难度精度、停用后发布可见性沿用审计待确认项。首轮录入建议拒绝超过 V1 精度的难度值。
- 建议公共查询只读取未删除题目的当前已通过版本。状态筛选应在受权限保护的工作台采用相应版本范围。中文单字召回与公式检索需独立验证。
- 近期记录建议先从题目、版本与审核时间线生成。若要求通用操作审计，再确认 V1 中无对应事件的记录范围。

阶段验收须记录后端与前端测试、真实 MySQL 结果、浏览器操作和 API 响应。未运行项保留待验证状态。

## 本轮实现进度

- 图片接口已接入本地文件存储、受控读写和管理员候选回收。`GET /api/files/cleanup-candidates` 返回候选，`DELETE /api/files/{id}` 重新检查宽限期和全部版本引用，按两阶段流程删除。图片存在性对账和自动调度仍待部署方案。
- 题目录入已接入同一事务内的快照保存、资源引用和微秒修订。自动保存从首次显式保存后开始。「放弃当前修改」仅针对未保存内容，已保存草稿处理策略仍待确认。
- 版本接口已支持草稿复制、版本详情、并存以及最新草稿提交，页面可并排比较两个快照。管理员审核可通过或驳回，普通 REVIEWER 的范围决策仍待确认。审核历史由 `GET /api/questions/{id}/reviews` 读取。
- 题库读取当前已通过的版本，状态筛选放在个人题目工作台。多字搜索使用 ngram，单字对索引文本使用包含匹配。统计数据直接来自 V1 表。近期记录覆盖草稿创建、提交和终审事件，V1 没有独立的通用操作流水或提交人字段。
- 初版操作参数采用 5 MiB 单图、24 小时回收宽限期、难度最多三位小数和草稿首次写入所需关联的 V1 下限。上线前需审核这些参数以及对象存储部署策略。

## 验收记录

- 最终执行 `./mvnw -q -Pmysql-it verify`，23 项后端单元测试和 23 项真实 MySQL 集成测试通过。新增测试覆盖图片上传与读权限、草稿资源引用、修订冲突、同题待审限制、旧待审版本发布、题库查询、统计及未引用图片回收。
- 前端类型检查、ESLint、格式检查、43 项 Vitest 测试和生产构建通过。构建提示编辑器代码块超过 500 kB。
- 通过真实 Chrome 和独立 MySQL 8.4 测试库验证管理员登录、创建上传和审核用户、分类编码、图片上传、多个草稿、过时草稿拒绝提交、驳回与重提、审核发布、管理员自审、中文单双字查询及统计。部分流程通过浏览器内同源 API 驱动。页面操作覆盖草稿打开、输入、自动保存后的列表刷新，以及已发布题目公式、图片和表格渲染。
- 验收使用 `BANK_EXCEPT_OWN` 审核范围。部署默认 `UNCONFIGURED`，可显式选择 `BANK_EXCEPT_OWN` 或 `BANK_INCLUDING_OWN`。生产策略仍须确认。审核历史接口为 `GET /api/reviews/history`，管理员可查看全量，审核员可查看本人记录。
- 已清理此次新增的隔离测试库、专用数据库账号和对应文件目录，并停止验收应用与 Chrome。保留原项目 MySQL 容器和数据库。
