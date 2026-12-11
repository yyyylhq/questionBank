# 题目数据模型与编辑器兼容性审计

## 1. 现有数据库模型

本次为静态审计。约束以 V1 SQL 的实际定义为准，业务语义以已审核设计为准。核对范围包括分类实体与 Mapper、Jackson JSON TypeHandler、编辑器扩展、序列化、图片处理、剪贴板、原型页面和测试样本。本文中的 API 和开发顺序均为建议。 [项目规范](../AGENTS.md) · [项目说明](../README.md) · [ER 模型](../database/docs/er-model.md) · [数据字典](../database/docs/data-dictionary.md) · [业务规则](../database/docs/business-rules.md) · [V1 SQL](../database/migrations/V1__init_schema.sql)

| 表 | 职责与约束 |
| --- | --- |
| `question` | 保存稳定题目 ID、创建人、逻辑删除审计和两个可空版本指针。`current_version_id` 为当前发布版本，`latest_version_id` 为最后创建的版本。两组复合外键均以题目 ID 约束版本归属。 |
| `question_version` | 保存每个版本的题干、作答数据、来源、分类、年级、难度、内容结构版本及审核状态。同题版本号唯一，生成列 `pending_slot` 和唯一键限制同题最多一个待审版本。 |
| `question_option` | 选择题选项按版本保存。`is_correct` 是单选和多选正确选项的唯一权威来源。 |
| `question_secondary_category` | 版本到副题型的多对多关联，同一副题型在一个版本中只出现一次。任务所列的 `question_type_sub` 在 V1 中不存在。 |
| `question_review` | 每版本最多一条终审记录，包含审核人、决定、意见及时间。业务上仅新增和查询，表级权限可进一步限制更新和删除。 |
| `file_resource` | 保存对象键、媒体类型、大小、上传者和存储状态等元数据。图片二进制保存在独立存储。 |
| `question_version_resource` | 按版本、文档位置及选项记录文件引用。同版本同文档位置多次引用同一文件时去重。 |
| `question_type`、`school` | 分别提供作答形式和来源学校引用。`question_category` 是知识点下的题型分类。 |

| 录入信息 | V1 字段与口径 |
| --- | --- |
| 题目名称或题干 | 无独立标题列。`content` 为必填题干 JSON，`content_text` 由服务端提取题干文字。`content_version` 标识 JSON 契约版本。 |
| 参考答案、解析 | `answer`、`analysis` 为可空 JSON。选择题的 `answer` 用 SQL NULL，提交时校验选项数量与正确数。非选择题通过 `answer` 保存答案，提交时须具有实质内容，且版本无选择题选项。解析是否必填待确认。 |
| 来源 | `source_year` 可空，现有 CHECK 允许四位年份 1000–9999。`school_id` 可空，引用 `school`。业务年份范围、字段必填性与同名学校处理待确认。 |
| 难度 | `difficulty DECIMAL(4,3)`，CHECK 为 0 到 1。教育测量定义为考生平均得分除以试题满分，数值越大表示越简单。初期可估计，未来可从作答数据计算。Service 应用十进制定点数校验原始输入，再按待确认的精度策略写入，防止越界值经舍入后通过。 |
| 作答形式 | `question_type_id` 引用 `question_type`。单选和多选至少两个选项，单选恰好一个正确，多选至少一个正确。计数与互斥由 Service 校验。 |
| 学段、学科与科目 | `stage_id` 和 `subject_id` 保存版本的学段和科目。当前模型用 `subject` 表示学科／科目筛选维度，暂无另一套独立学科字段。 |
| 年级与分类 | `min_grade_id` 为一个最低适用年级。`primary_category_id` 为一个主题型，零到多个副题型保存在版本关联表。 |

Java 侧已有 `EducationStage`、`Grade` 和分类查询映射。题目和审核包目前未实现业务 Entity、Mapper 或 Service。`JsonDocumentTypeHandler` 使用 Jackson 读写 JSON 树，区分 Java `null` 对应的 SQL NULL 与 `NullNode` 对应的 JSON 字面量 `null`，并保留字符串和节点结构。该处理器不执行 Tiptap 语义检查。未来的 Mapper 需显式绑定相应 JSON 属性，Service 按字段约定区分 SQL NULL、JSON null 和空文档。 [分类代码](../backend/src/main/java/com/questionbank/taxonomy/) · [题目包](../backend/src/main/java/com/questionbank/question/) · [审核包](../backend/src/main/java/com/questionbank/review/) · [TypeHandler](../backend/src/main/java/com/questionbank/common/mybatis/JsonDocumentTypeHandler.java)

## 2. 编辑器 JSON 兼容性矩阵

矩阵中的「直接」指已通过字段类型、嵌套和位置校验后，节点或 mark 可以原样进入 `content_version=1` 的文档。题干、答案、解析与选项共用同一契约。数据库 JSON 列检查 JSON 语法，业务白名单需要 Java Service 实现。 [V1 文档契约](../database/docs/business-rules.md#tiptap-文档契约) · [编辑器扩展](../frontend/src/components/editor/extensions.ts) · [序列化](../frontend/src/components/editor/documents.ts)

| 节点或 mark | 兼容性 | 保存条件 |
| --- | --- | --- |
| `doc` | 直接 | 唯一根节点，空草稿可用空段落。原型导出外壳须先拆包。 |
| `paragraph` | 直接 | 允许的子节点为文本、换行和行内公式。 |
| `text` | 直接 | 非空文本，可携带白名单 marks。 |
| `hardBreak` | 直接 | 段落内叶节点。 |
| `bold` | 直接 | 仅含 `type`。 |
| `italic` | 直接 | 仅含 `type`。 |
| `underline` | 直接 | 仅含 `type`。 |
| `subscript` | 直接 | 仅含 `type`。 |
| `superscript` | 直接 | 仅含 `type`。 |
| `inlineMath` | 直接 | 段落内保存非空原始 `attrs.latex`。 |
| `blockMath` | 直接 | 在文档或单元格允许的块位置保存非空原始 `attrs.latex`。 |
| `image` | 有条件转换 | 先将临时图片换为受控资源 ID。节点只保存正 BIGINT 十进制字符串 `resourceId` 和可选 `alt`。生产导出可去除默认布局属性，非默认 `width`、`align` 会被当前转换拒绝。若需保留布局，须先扩展并审核 JSON 契约。 |
| `table` | 直接 | 一行以上、网格有效、无嵌套表格。 |
| `tableRow` | 有条件直接 | V1 要求每行至少一个显式单元格。编辑器可以保留被上方跨行合并完全覆盖的空行，生产转换会拒绝。保留该形状需调整并审核 JSON 契约。 |
| `tableCell` | 有条件直接 | 保留合法 `rowspan`、`colspan` 和可选 `colwidth`；默认空列宽可省略。原型允许列宽占位值 0，生产转换拒绝。 |
| `tableHeader` | 有条件直接 | 同普通单元格的合法跨度、宽度和内容规则，表头类型保留。 |
| `strike`、`bulletList`、`orderedList`、`listItem` | 暂禁 | 原型支持，V1 持久化白名单未纳入。生产入口应禁用或在校验时明确提示。 |
| `heading`、任意 HTML/CSS、嵌套表格、外部图片地址 | 禁止持久化 | 标题节点在当前扩展中关闭。外部 HTML/CSS 只用于剪贴板解析，未知节点与属性拒绝保存。 |

原型导出把每段内容包装为 `{format, document, images}`，演示页再汇总题干、答案和解析。服务端保存单段 `doc`。LaTeX 源码以字符串往返，KaTeX 使用受限渲染，渲染 HTML 留在视图层。生产校验还要覆盖未知版本、允许属性、跨度网格、资源可用性、文档长度与嵌套深度。服务端生成 `content_text` 时提取可见文字和换行边界，跳过公式源码并保留公式前后的文字边界。 [编辑器组件](../frontend/src/components/editor/QuestionEditor.vue) · [演示页](../frontend/src/views/editor/EditorPlaygroundView.vue) · [数据库验证记录](../database/README.md)

剪贴板清理逻辑重建允许的表格和文本结构，保留可识别的合并跨度与白名单排版，清理外部样式、任意属性和不受支持的对象。嵌套表格降级为文本，无法恢复的网格降级为段落。README 记载了 macOS Excel 16.115.2 和 Word 16.115.3 的原生 HTML 样本送入 Chrome 粘贴事件后的结果。该证据覆盖记录中的样本，复杂合并、其他 Office 版本与操作系统仍需验证。 [剪贴板实现](../frontend/src/components/editor/clipboard.ts) · [Office 样本](../frontend/src/components/editor/officeFixtures.ts) · [既有验证记录](../README.md)

## 3. 图片资源生命周期

1. **本地预览**。当前原型为图片分配临时 ID，Data URL 存在本地 `images` 资产表，支持 PNG、JPEG、WebP、GIF，单张原型上限 5 MiB。页面刷新会重新载入演示内容。现有 `ImageResources` 接口可作为未来上传与预览适配点。
2. **上传与注册**。建议提供独立、有鉴权的图片上传接口。服务端验证真实格式、大小及上传权限，将二进制写入对象存储，再登记 `file_resource`，返回正 BIGINT 十进制字符串 ID。对象键保持唯一且不可复用。存储写入和数据库登记之间需要补偿与对账，避免孤儿对象。预览使用受控读取接口或短期签名地址。
3. **保存与复制**。替换临时 ID 后，Service 遍历 JSON 生成版本资源引用，并在保存事务内锁定资源、检查 `AVAILABLE` 和访问权限。位置分为 `CONTENT`、`ANSWER`、`ANALYSIS`、`OPTION`。仅 `OPTION` 要求 `option_id`，复合外键约束该选项属于同版本。生成列 `option_scope` 支持在空选项场景下去重。同一图片可以被多个版本引用。复制版本时复用图片资源并重建关联，选项图须重映射到新选项 ID。
4. **修改草稿或删除题目**。从草稿移除图片或替换选项时，在草稿保存事务内同步关联，先解除需要删除的选项上的资源引用。已审核题目的逻辑删除保留全部历史、审核记录和资源引用。整份草稿的删除权限、删除方式与指针回退目前待确认。若后续批准删除从未提交的草稿，应先锁题目，处理指针及关联的外键顺序，并明确是否允许复用版本号；其资源只有在所有引用解除后才可进入回收。
5. **回收未引用文件**。建议为独立上传到首次保存留出宽限期。清理端与新增引用端都锁资源行，确认所有版本均无引用后标记 `DELETE_PENDING`，禁止新引用。提交状态后执行可重试的存储删除，确认对象删除再复核并清理元数据。历史、草稿和已逻辑删除题目的引用均计入。清理期限、权限、失败重试及对账方式仍需确定。

[图片适配实现](../frontend/src/components/editor/images.ts) · [资源生命周期规则](../database/docs/business-rules.md#图片与逻辑删除)

## 4. 题目与分类关联

完整路径为学段 → 科目 → 板块 → 知识点 → 题型。每个版本以 `primary_category_id` 指定唯一主题型。Service 由主题型追溯知识点、板块、科目和学段，核对录入时选择的知识点与路径；V1 无独立的版本知识点列。由路径填充 `subject_id`、`stage_id`，并逐一校验副题型与主题型同学段、同科目、不同 ID。副题型可以跨板块与知识点。保存和提交应复用同一分类路径校验，并执行当时适用的分类状态规则。

数据库对基础引用、同版本副题型去重以及 `(min_grade_id, stage_id)` 一致性提供约束。分散的外键无法证明主题型的完整路径与版本科目一致，也无法保证副题型范围或主题型与副题型互斥。停用后既有发布题目的展示与审核行为沿用待确认项。

学生查询使用 `学生年级.level_order >= 题目最低年级.level_order`，并同时匹配所选学段、科目等条件。高一、高二、高三均满足高一下限。初二下限也能在数值上匹配高中年级，最终仍以学段和科目筛选决定是否返回题目。 [分类和年级规则](../database/docs/business-rules.md) · [现有分类 Service](../backend/src/main/java/com/questionbank/taxonomy/service/TaxonomyService.java)

## 5. 版本管理流程

| 操作 | 事务语义与公共可见性 |
| --- | --- |
| 首次创建 | 先插入版本指针为空的题目，再创建首份 `DRAFT`，回填 `latest_version_id`。首次通过前不进入公共题库。 |
| 保存或复制草稿 | 同题可并存多个 `DRAFT`，各草稿可重复编辑，保存包含选项、副题型和资源。复制旧草稿、驳回版本或已通过版本时分配新版本号并更新最新指针。 |
| `DRAFT → PENDING` | 仅最新创建的版本可提交，且同题当前无待审。过时草稿只能复制为新草稿后再按条件提交。通过完整性校验后写提交时间并冻结版本及依赖集合。 |
| `PENDING → APPROVED` | 确认有效审核权限和待审状态，在同一事务更新状态、追加终审记录并切换当前指针。保留所有既往版本。 |
| `PENDING → REJECTED` | 原子更新终审状态并追加记录，当前发布指针保持原值。需要修改时复制出新草稿。 |
| 旧待审与新草稿并存 | 最新限制只在提交时执行。旧的 `PENDING` 可以终审，新草稿仍为 latest。旧待审通过时可成为 current，驳回时保留原 current。 |

所有同题写入应先锁题目，再锁相关版本，最后处理依赖行。复合外键只检查指针归属，当前指针指向 `APPROVED`、最新指针对应最大已创建版本号和提交时的快照冻结由 Service 保证。公共查询统一限定题目未逻辑删除，且当前指针关联的版本为 `APPROVED`。并发编辑建议在事务锁外增加客户端所见修订的前置校验，避免静默覆盖同一草稿。版本号标识版本身份，同一草稿的多次编辑仍需独立区分。现有 IAM 允许 ADMIN 与 REVIEWER 进入审核权限范围，管理员可审核自己上传的题目，普通审核员的授权范围待确认。 [版本与审核规则](../database/docs/business-rules.md#版本与审核) · [后端审核权限注解](../backend/src/main/java/com/questionbank/security/CanReviewQuestions.java)

## 6. 不兼容项及风险

| 发现 | 影响与待确认决策 |
| --- | --- |
| 原型支持额外排版、图片布局和部分特殊表格形状 | 保持 V1 时需要生产模式收窄编辑能力或返回明确的节点路径和错误。保留图片布局、通栏纵向合并形成的空行或额外排版前，需审核内容契约及兼容读取策略。 |
| 题干、难度、分类、最低年级和作答形式等在 DRAFT 也有非空字段 | 创建空白页面可以只在客户端维护，首次写库需采集必要元数据。若要求在这些数据缺失时进行服务器端自动保存，需先确认产品要求与持久化方案。 |
| JSON 内的资源 ID 与关系表分开保存 | 两者必须由服务端从同一份校验后的 JSON 推导并原子写入。仅校验外键会漏掉 JSON 中的资源。 |
| SQL NULL、JSON null 和空文档均可表示不同状态 | 选择题答案使用 SQL NULL。空草稿文档采用空段落。未提供的解析及 JSON null 的 API 语义应明确。 |
| 数据库能检查部分形状，完整规则尚无题目 Service | 选项计数、分类路径、提交冻结、审核权限、可见性和 JSON 语义需要服务端测试，不能由已存在的外键或 TypeHandler 推定通过。 |
| 全文检索覆盖范围有限 | 数据库 README 已记录 `ngram_token_size=2` 时样本的中文多字查询命中、单字查询无命中。面向教师的查询验收仍应补充实际语料，原始 LaTeX 继续排除，公式检索方案待确认。 |
| 资源和编辑策略仍有空缺 | 待确认上传权限、图片和文档限制、垃圾回收时限、草稿整份删除及待审版本在题目删除后的处理。科目编码映射、学校与来源要求、解析必填性和难度精度继续使用现有待确认清单。 |

## 7. 题目录入 API 设计建议

以下路径为拟议接口。请求与响应沿用现有 API 包装，权限以服务端校验为准。

| 方法与路径 | 建议语义 |
| --- | --- |
| `POST /api/files/images` | multipart 上传图片，返回资源 ID 与必要的预览信息。 |
| `GET /api/files/{resourceId}` | 校验资源读取权限后提供图像响应或短期可访问地址。 |
| `POST /api/questions` | 原子创建题目和首份草稿，返回题目、版本和编辑修订信息。 |
| `GET /api/questions/{id}/versions/{versionId}` | 读取可访问的版本与关联数据，供草稿编辑或审核。 |
| `PUT /api/questions/{id}/versions/{versionId}` | 保存完整草稿快照，检查同题归属、状态、权限和编辑前置条件。 |
| `POST /api/questions/{id}/drafts` | 根据 `sourceVersionId` 复制快照，以新版本号创建草稿。 |
| `POST /api/questions/{id}/versions/{versionId}/submit` | 只提交最新 DRAFT。返回过时草稿或同题待审冲突。 |
| `POST /api/questions/{id}/versions/{versionId}/review` | 接收终审决定和意见，原子保存状态、审核记录和发布指针。 |
| 公共题库查询 | 单独定义公开响应范围，统一读取当前发布版本并排除逻辑删除题目。 |

保存请求建议包含 `contentVersion`、题干/答案/解析、来源年份/学校、难度、作答形式、主题型、最低年级、副题型列表和选项列表。选项包含位置、文档和正确标志。学段和科目由服务端按主题型推导。若请求同时带所选知识点，仅用于路径核对。数据库 BIGINT ID 建议在 JSON 中用十进制字符串传输，避免浏览器整数精度丢失。纯文本索引和图片引用集合均从服务端校验通过的内容派生。建议区分字段非法、无权限、资源不可见和状态冲突，并使用可定位到文档、节点或选项的错误明细。

## 8. 推荐开发顺序

1. 确认生产编辑器的 V1 功能范围、表格边界、草稿必填项及文件生命周期策略。
2. 用现有原型样本建立跨前后端 JSON 契约测试。实现服务端文档校验和 `content_text` 提取，覆盖公式、合并跨度、SQL NULL 与 JSON null。
3. 实现图片上传、受控读取与引用管理，验证删除、重试和临时上传清理。
4. 实现分类路径、选项、版本及资源一致性的草稿保存和复制，验证同一题目并发写入及回滚。
5. 接入提交、审核、发布、逻辑删除与公共查询，再完成浏览器和真实 MySQL 联调，验证中文搜索行为。

## 9. 是否需要数据库 V2

在沿用 V1 字段、持久化白名单和版本规则的前提下，本次未发现阻塞首版题目录入的必需数据库迁移。现有 JSON 列与 `content_version` 可承载经审核的后续内容契约；新增富文本节点、图片布局属性或表格形状时，首先要确定结构兼容与业务校验，独立评估是否涉及 DDL。

如果确认需要独立题名、独立学科维度、缺失必填元数据时保存服务器草稿、专用编辑修订列、持续递增的版本高水位或持久化的存储补偿任务，再评估数据库 V2。当前结论来自仓库静态审计，未在本次运行应用、浏览器或数据库验证。
