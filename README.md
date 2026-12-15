# SDDP · 项目系统开发设计工作台

> 从需求文档出发，产出**细到类与接口的 DDD 设计**，并让 FPA 功能点估算成为**设计的副产物**而不是一次独立的手工活。

一句话链路：

```
需求原文 → 需求基线 → 限界上下文 → 聚合/实体/字段 → 用例(事务) → 接口契约 + DDL → FPA 功能点 → 工作量/报价
             每一步都可回溯：任何一个功能点都能点回它来自哪条需求、哪个类、哪个接口
```

---

## 1. 它解决什么问题

FPA（功能点分析）本身的公式不难，难的是**计数之前的那份清单**：哪些算 ILF、哪些算 EI、一条需求拆成几个事务。这份清单靠人工整理，既慢又随人而异，评审时被问一句"这个 15 个 DET 怎么来的"就答不上来。

SDDP 的做法是把顺序倒过来：

1. 先让开发**必须**把系统设计成"上下文—聚合—用例—接口"这份结构（这一步本来就要做，不做就没法开发）；
2. 再从这份结构里**按固定规则推导**出功能点清单，每一行都带推导依据；
3. 甲方面向客户看业务视图（谁、在哪个模块、处理什么单据），评审面向 FPA 视图（ILF/EI/EO/EQ + DET/RET/FTR），开发面向领域视图（类、表、接口）。

因此**同一份模型，三套视图**，不存在"给客户看的图"和"给开发用的代码"两套东西各写一遍的问题。

## 2. 快速开始

需要 JDK 21（`pom.xml` 里 `<java.version>21</java.version>`）、Node 18+（仅改前端时需要）。

```bash
# 后端（已内置构建好的前端静态资源，clone 即可跑）
cd backend
mvn -DskipTests package
java -jar target/sddp-backend-0.1.0.jar
# 打开 http://localhost:8090
```

首次启动会自动建 H2 文件库（`backend/data/`）并写入一个示例项目（汕头市红十字会捐赠平台：5 上下文 / 6 聚合 / 16 用例）。删掉 `data/` 目录即可重置。

改前端：

```bash
cd frontend
npm install
npm run dev      # 开发态，代理 /api 到 8090
npm run build    # 产物直接落到 backend/src/main/resources/static
```

## 3. 界面

| 页面 | 给谁看 | 内容 |
|---|---|---|
| 项目总览 | 所有人 | 追溯链六个环的数量、当前卡点、门禁结论、按模块分布 |
| 需求基线 | 售前/开发 | 需求条目（可增删改）、来源、置信度、归属上下文 |
| 领域设计 | 开发 | 上下文 → 聚合（含表名、DET、字段数）→ 字段 / 用例 两级下钻 |
| 接口与结构 | 开发 | 接口清单、OpenAPI 3.0、建表 DDL、设计说明书 Markdown |
| 三套视图 | 客户 + 评审 | 业务视图（模块/单据/步骤）、领域视图（SVG 分层图）、评审视图（FPA 表 + 门禁） |
| 估算与报告 | 售前 | 参数（生产率/单价/RUF/缓冲）、GSC 14 项、敏感性三情景、导出 |
| AI 实验台 | 开发 | 粘贴需求文本 → 五步流程 → 候选对象逐条采纳/丢弃 → 运行记录对比 |

## 4. 技术栈与取舍

| 项 | 选择 | 原因 |
|---|---|---|
| 后端 | Spring Boot 3.5 + Spring AI 1.0.9 | 用户指定；Spring AI 只作为**可选通道**，不配 key 也能跑 |
| 数据库 | H2 文件模式（可换 PostgreSQL） | 零依赖可跑，评审演示不用先装数据库。JPA 实体不依赖 H2 方言，换 PG 只改 `application.yml` |
| 前端 | Vue 3 + Vite + axios，无 UI 库、无 pinia | 页面量小，自建 store 与 CSS 变量即可；少一层依赖少一类坑 |
| 图 | 手写 SVG 分层图（`components/Graph.vue`） | 元模型层级固定（上下文→聚合→用例→接口），不需要通用图引擎；可离线、无第三方库 |
| AI | 三通道：`heuristic` / `llm` / `spring-ai` | 规则引擎是**基线**（可复现、可单测、零成本），大模型是**增量**。没有基线就没法判断模型值不值 |

## 5. 目录结构

```
backend/src/main/java/com/sddp/
├── domain/        JPA 实体（Project / Requirement / BoundedContextModel / AggregateModel /
│                  FieldDef / UseCaseModel / ApiEndpoint / FpItem / GuardrailIssue /
│                  AiCandidate / AiRun / EstimationParam）
├── repository/    对应 Spring Data 仓库
├── engine/        纯计算层，不依赖 web
│   ├── FpaCalculator     IFPUG 3×3 复杂度矩阵 + 权重 + VAF（纯静态函数，便于单测）
│   ├── Naming            中文→英文命名（业务词典 > 拼音 > 去重）、动作→EI/EQ/EO、HTTP 方法
│   ├── DerivationService 聚合→ILF/EIF、用例→事务、生成 ApiEndpoint、跑门禁
│   ├── GuardrailEngine   GR01~GR12 规则与目录
│   ├── EstimationService UFP/VAF/AFP/人时/人日/人月/成本/报价/敏感性
│   ├── ContractService   OpenAPI / DDL / Markdown 设计说明书
│   └── ViewService       business / domain / fpa / overview 四套视图
├── ai/
│   ├── HeuristicGateway  离线规则抽取（章节→需求、名词→实体、动词→用例、字段模板）
│   ├── LlmGateway        OpenAI 兼容 /chat/completions（DeepSeek/通义/vLLM/Ollama 都行）
│   ├── SpringAiGateway   Spring AI ChatClient 通道（条件装配）
│   ├── DesignPrompt      结构化 JSON 提示词
│   └── AiOrchestrator    五步流程、候选落库、采纳、失败降级
├── api/           REST 控制器（项目 / 设计 / 视图 / 导出 / AI）
├── seed/          示例数据
└── config/        CORS、SPA 路由转发

frontend/src/
├── views/         Overview / Requirements / Model / Contracts / Views / Estimation / AiLab
├── components/    Graph.vue（SVG 分层图）
├── api.js         axios 封装 + 数字格式化
└── store.js       极简响应式 store（项目、当前视图、toast）

docs/
├── HANDOFF.md     给接手的 coding AI：先读什么、哪些不能改、怎么加功能
├── ARCHITECTURE.md 元模型、追溯链、数据表、推导规则
├── FPA-RULES.md   FPA 计数口径与门禁规则（这是我们和评审之间的合同）
└── AI-PIPELINE.md AI 五步流程设计 + 实测记录与调优过程
```

## 6. 主要接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/projects` | 项目列表 |
| POST | `/api/projects` | 新建项目（自动建默认估算参数） |
| GET | `/api/projects/{id}/overview` | 总览（追溯链、卡点、门禁、模块分布） |
| GET/PUT | `/api/projects/{id}/params` | 估算参数（改完重算） |
| CRUD | `/api/projects/{id}/requirements\|contexts\|aggregates\|use-cases` | 设计主体 |
| PUT | `/api/projects/{id}/aggregates/{aid}/fields` | 批量保存字段 |
| POST | `/api/projects/{id}/derive` | **推导**：聚合→ILF、用例→事务、生成接口、跑门禁、重算 FP |
| GET | `/api/projects/{id}/views/{business\|domain\|fpa}` | 三套视图 |
| GET | `/api/projects/{id}/export/{openapi\|ddl\|design.md\|fpa.csv}` | 交付物导出 |
| GET | `/api/ai/status` | 三通道可用性 |
| POST | `/api/projects/{id}/ai/run` | 跑 AI 流程 `{text, mode, autoApply}` |
| GET | `/api/projects/{id}/ai/candidates?status=PENDING` | 候选对象 |
| POST | `/api/ai/candidates/{id}/accept\|reject`、`/api/projects/{id}/ai/accept-all` | 人工裁决 |
| GET | `/api/projects/{id}/ai/runs` | 运行记录（用于不同通道 A/B 对比） |

## 7. AI 通道配置

默认 `heuristic` 通道无需任何配置。接大模型：

```bash
export AI_API_KEY=sk-xxx
export AI_BASE_URL=https://api.deepseek.com/v1   # 通义/vLLM/Ollama 换这里
export AI_MODEL=deepseek-chat
```

或走 Spring AI 通道：`AI_MODE=spring-ai` 并配置 `spring.ai.openai.*`。
**任何通道失败都会自动退回规则引擎并落日志**，不会让流程卡死——设计上不允许"AI 挂了就干不了活"。

## 8. 现在做到了什么 / 还没做什么

已跑通（本机验证）：

- 12 条示例需求 → AI 抽取 → 一键采纳 → 推导 → **6 个聚合 / 17 个用例 / 23 个功能点 / UFP 96 / AFP 96 / 96 人日 / 报价 16.56 万**，门禁仅 1 条"EQ→EO 类型误判"待核对。
- 三套视图、OpenAPI 12 条路径、DDL、Markdown 设计说明书、FPA CSV 均可导出。
- 前端 7 个页面全部有数据、无控制台错误。

未做（有意留白，见 `docs/HANDOFF.md` 的路线建议）：

- 账号与权限、评审流转（当前是单机单人模式）。
- PostgreSQL + Docker Compose 部署编排（当前 H2 文件库）。
- 大模型通道未接真实 key 实测（只有规则引擎的实测数据与对照设计）。
- 需求文档（Word/PDF）上传解析（当前是粘贴纯文本）。