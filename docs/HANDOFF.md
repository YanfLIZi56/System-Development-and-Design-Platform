# 给接手的 Coding AI（先读这一份）

这份文档的读者是**另一个 AI 或另一个开发者**。读完你应该能：判断改哪里、知道哪些不能碰、能在 30 分钟内跑起来并验证一次改动。

## 1. 五分钟理解它是什么

一个 Spring Boot + Vue3 的单体应用，做三件事：

1. **设计建模**：需求 → 上下文 → 聚合（含字段）→ 用例 → 接口契约/DDL。
2. **规则推导**：从上面这份模型按固定规则算出 FPA 功能点，并跑门禁检查。
3. **AI 抽取**：把需求文本自动变成上面那份模型的**候选**，人确认后才落库。

关键设计判断（这些是刻意的，不是没做完）：

- **聚合根 = 1 个 ILF，不是"一张表 = 一个 ILF"**。表可以有子表/明细表，但逻辑文件只有一个。
- **用例 = 事务计数单位**；类与接口只是"证据"，不单独计功能点。
- **AI 只出候选**。任何候选都必须经 `accept` 才进入设计基线，`reject` 会留下记录。这条不能改。
- **推导是纯函数式的重算**：`POST /derive` 会重建 FpItem / ApiEndpoint / GuardrailIssue。不要在别处偷偷改这些表。

## 2. 十分钟跑起来

```bash
cd backend
mvn -DskipTests package          # 需要 JDK 21
java -jar target/sddp-backend-0.1.0.jar
# http://localhost:8090  ← 前端已打进 static
```

验证一次全链路（不用打开浏览器）：

```bash
# 1) 新建项目，拿到 id（示例返回 id=1）
curl -s -X POST localhost:8090/api/projects -H 'Content-Type: application/json' \
  -d '{"name":"验证项目","client":"内部"}'

# 2) 跑 AI 抽取（规则引擎，不需要 key）
curl -s -X POST localhost:8090/api/projects/1/ai/run -H 'Content-Type: application/json' \
  -d '{"text":"1. 工作人员登记捐赠单，录入捐赠人姓名、金额、捐赠日期。\n2. 按捐赠日期查询捐赠记录。","mode":"heuristic"}'

# 3) 采纳全部候选 + 推导
curl -s -X POST localhost:8090/api/projects/1/ai/accept-all
curl -s -X POST localhost:8090/api/projects/1/derive

# 4) 看结果
curl -s localhost:8090/api/projects/1/views/fpa | head -c 600
```

## 3. 代码地图（按"我要改什么"索引）

| 我想改 | 去这里 |
|---|---|
| FPA 复杂度矩阵、权重、VAF | `engine/FpaCalculator.java`（纯静态，改完全局生效） |
| 中文→英文命名、动作→EI/EQ/EO | `engine/Naming.java`（业务词典 `dict` 在最上面，优先补词典而不是改算法） |
| 聚合→ILF、用例→事务、DET/RET/FTR 怎么数 | `engine/DerivationService.java` |
| 门禁规则 GR01~GR12 | `engine/GuardrailEngine.java`（规则说明文案与判定必须一起改） |
| 人日/报价/敏感性 | `engine/EstimationService.java` |
| OpenAPI / DDL / 设计说明书 | `engine/ContractService.java` |
| 三套视图的 JSON 形状 | `engine/ViewService.java`（前端 `views/*.vue` 直接吃这个 JSON） |
| AI 五步流程、候选采纳 | `ai/AiOrchestrator.java` |
| 离线抽取规则（实体/动词/字段） | `ai/HeuristicGateway.java`（**改动前务必读 §5 的坑**） |
| 大模型提示词 | `ai/DesignPrompt.java` |
| 页面 | `frontend/src/views/*.vue` + `App.vue` 的 NAV 数组 |

新增一个页面要注意三处：`NAV` 数组、`VIEWS` 映射、`views/` 下新建组件。

## 4. 数据模型速记

```
Project ─┬─ Requirement (code, module, contextId, seq)
         ├─ BoundedContextModel (name, type: CORE/SUPPORTING, track: FULL_DDD/LITE)
         ├─ AggregateModel (name, tableName, contextId, kind, isRoot) ── FieldDef[]
         ├─ UseCaseModel (name, action, aggregateId, refAggregates, elements) ── ApiEndpoint
         ├─ FpItem (fpType, det, ret, ftr, complexity, weight, ruf, basis)
         ├─ GuardrailIssue (ruleCode, severity: ERROR/WARN/INFO, title, suggestion)
         ├─ AiRun (mode, model, status, counts, latencyMs, stepLog) ── AiCandidate (kind, payload JSON, status)
         └─ EstimationParam (productivity, hoursPerDay, daysPerMonth, rate, buffer, rufNew/Mod/Reuse, gsc)
```

`AggregateModel.tableName` 允许人工覆盖；为空时由 `Naming` 生成。
`FpItem.basis` 是给评审看的**一句话推导依据**，任何改动都要保证它仍然说得通——这是这个系统最重要的字段之一。

## 5. 已知的坑（血泪教训，别重踩）

1. **端口 8080 可能被环境里的 caddy/nginx 占着**，本机默认用 8090（`application.yml`）。`curl` 对 404 也返回退出码 0，判断服务是否起来请用 `ss -ltnp | grep 8090` 或看返回体。
2. **H2 文件库只允许单实例**。上一个进程没退干净就启动会报 lock。先停进程再起。
3. `pkill -f sddp-backend` 会把**包含该字符串的当前 shell**一起杀掉（命令行自匹配）。用 `pkill -f "sddp-backend-0.1.0.ja[r]"` 并把"停服务"和"起服务"分成两条命令。
4. **前端静态资源是 vite 直接产出到 `backend/src/main/resources/static`**。改完前端不 `npm run build` 直接打 jar，等于没改。`index.html` 引用的 hash 文件名会变，别手写死名字。
5. **中文切词没有银弹**。`HeuristicGateway` 的实体归一化按顺序做四件事：剥角色 → 剥动作词 → 剥介词 → 校验后缀。顺序错一步就会得到"仓库管理员登记物资"这种假实体。改这里请先读 `AI-PIPELINE.md` 的调优记录。
6. 单字符介词（对/把/将/按…）**不能无脑切**："受助**对**象"会被切成"象"。所以 `afterAny/afterAnyChars` 里都加了 `looksLikeEntity()` 守卫：切完必须仍以业务后缀结尾。
7. `Map.of` 最多 10 对、方法参数最多 255 槽——曾因为这两点各挂过一次编译，长 map 用 `Map.ofEntries`，构造 JSON 用 `LinkedHashMap` 逐个 put。
8. OpenAPI 里 `path + method` 重复会**静默覆盖**接口，所以 `ContractService` 里有冲突检测，冲突时追加 `-{seq}` 后缀。改生成逻辑时别把这段删掉。
9. **派生 delete 方法必须显式加 `@Transactional`**（`AiCandidateRepository.deleteByProjectIdAndStatusAndKind`）。不加也能跑——直到某一轮真的删到行，就抛 `No EntityManager with actual transaction available`，然后被降级逻辑吞掉，表现为"流程日志里多一行失败但结果又对了"。这类"只在有数据时才炸"的坑最难查。

## 6. 加功能的推荐路径

- **加一种功能点类型或计数口径**：先改 `FPA-RULES.md`（把口径写成人话），再改 `FpaCalculator` / `DerivationService`，最后改 `GuardrailEngine` 增加对应校验。文档先行，否则口径会散在代码里。
- **接新的大模型供应商**：只需实现 `AiGateway`（`String mode()` + `boolean available()` + `DesignDraft draft(text, projectName)`），在 `AiOrchestrator` 里注册通道即可。`LlmGateway` 已经是 OpenAI 兼容的通用实现，多数供应商改 `baseUrl` 就够。
- **换 PostgreSQL**：改 `application.yml` 的 datasource，加 `org.postgresql:postgresql` 依赖，把 `ddl-auto` 从 `update` 改为 `validate` 后按 `export/ddl` 手工建表。JPA 实体里没有 H2 专有用法。
- **做评审流转**：在 `Project` 上加 `status`，新增 `ReviewRecord` 实体，`derive` 前校验状态。**不要**把评审状态塞进 `GuardrailIssue`，那是规则问题不是流程状态。

## 7. 验收标准（改完自检）

1. `POST /derive` 返回后，`GET /views/fpa` 的 `summary.afp` 与 `items` 的加权和一致。
2. `GET /views/domain` 的 `nodes`/`edges` 没有孤立节点（除无接口的聚合）。
3. 任一 `FpItem.basis` 都能对应到一条需求或一个聚合，不能是空话。
4. 前端 7 个页面切换无控制台报错，`/api/projects/null` 这类请求不应出现（`App.vue` 里已用 `v-if="store.projectId"` 挡住，别拆掉）。
5. 改 `HeuristicGateway` 后，用「红十字会捐赠」示例文本（见 `AI-PIPELINE.md` 附录）跑一遍，聚合数应在 5~8、用例数在 12~20 之间；如果变成 3 或 26，说明归一化或绑定退化了。