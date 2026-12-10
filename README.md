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
| `database/` | MySQL 建表和结构变更脚本 |
| `docs/` | 业务规则与设计文档 |
| `AGENTS.md` | 项目业务规则与开发规范 |

## 本地开发环境

- 使用 Git 管理版本。
- 前端使用 npm 管理依赖。Node.js 版本要求为 `^22.13.0 || >=24.0.0`。
- 后端需要 JDK 25 和 Maven。可通过 `java -version` 和 `mvn -version` 确认命令行与 Maven 均使用 Java 25。
- 数据库相关开发需要 MySQL 8。连接参数与 SQL 脚本执行顺序将在数据库配置就绪后补充。

## 本地启动

### 前端（已完成工程初始化）

前端已接入 Vue Router、Pinia 和 Element Plus，提供首页、Axios 请求实例及其单元测试。题库业务页面与后端接口联调待实现。

在仓库根目录运行以下命令，按锁文件安装依赖并启动 Vite 开发服务器。

```sh
cd frontend
npm ci
npm run dev
```

在 `frontend/` 目录中运行以下命令，完成类型检查、代码检查、格式检查、单元测试和生产构建。

```sh
npm run type-check
npm run lint
npm run format:check
npm run test
npm run build
```

### 后端（待完成）

`backend/` 尚未初始化。工程建立并完成本地开发配置后，计划在该目录运行 `mvn spring-boot:run` 启动服务。
