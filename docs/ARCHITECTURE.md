# 架构与元模型

## 1. 为什么要"一份模型，三套视图"

大部分团队的失败模式是这样：给客户的流程图用 Visio 画一遍，开发的类图用 draw.io 再画一遍，功能点用 Excel 又数一遍。三份东西各自维护，改一处要同步三处，最后没有一份是准的。

SDDP 反过来：**只维护一份模型**（上下文/聚合/字段/用例），三套视图都是它的投影。

| 视图 | 端点 | 面向 | 只出现什么 | 刻意不出现什么 |
|---|---|---|---|---|
| 业务视图 | `GET /views/business` | 甲方、业务方 | 模块、角色、单据、业务步骤 | 类名、接口、表名、DET |
| 领域视图 | `GET /views/domain` | 开发 | 上下文、聚合（类名+表名）、用例、接口、依赖边 | 报价、人日 |
| 评审视图 | `GET /views/fpa` | 评审、监理 | FP 类型、DET/RET/FTR、复杂度、权重、门禁 | 实现细节 |

"试图让一张类图同时让客户看懂、让开发照着写、让评审照着数"是行业里反复踩的坑：客户看不懂类图，开发不看流程图，评审两样都不信。分开做投影才是正解。

## 2. 元模型

```
Project（项目：客户、版本、轨道 FULL_DDD/LITE、范围）
 └─ BoundedContextModel（限界上下文：CORE / SUPPORTING / GENERIC，轨道）
     └─ AggregateModel（聚合：name=类名, tableName=表名, isRoot, reuse）
         ├─ FieldDef（字段：name, type, pk, required, countable ← 是否计入 DET）
         └─ UseCaseModel（用例=一个事务：action=CREATE/UPDATE/.../QUERY/STAT/EXPORT）
             ├─ elements（界面/报文字段，逗号分隔 → DET）
             ├─ refAggregates（引用的其他聚合 → FTR）
             └─ ApiEndpoint（推导出的接口：method + path）
Requirement（需求条目：code、module、contextId ← 回溯锚点）
FpItem（功能点：fpType、det、ret、ftr、complexity、weight、ruf、basis ← 推导依据）
```

## 3. 五条追溯链

任何一行数字都要能点回原点，这是评审真正会追问的东西：

```
需求 REQ-007
  → 上下文 物资管理
    → 聚合 预警报表（ILF，表 t_warning_report）
      → 用例 统计预警报表（EO）
        → 接口 GET /api/warning-report/stat
          → FpItem #23：EO，DET 6，FTR 1，低复杂度，权重 4，basis="用例「统计预警报表」→ EO ..."
```

`FpItem.basis` 把这条链的一句话写进每一行，导出 CSV 时评审可以直接照着核。

## 4. 推导规则（`DerivationService`）

### 4.1 数据功能

| 来源 | 判定 | 说明 |
|---|---|---|
| 聚合，`isRoot=true` 且非外部 | **ILF** | 聚合根 = 1 个逻辑文件。子表/明细表不单独计 |
| 聚合，标记为外部只读 | **EIF** | 只被引用不被维护 |
| DET | `countable=true` 的字段数 | 主键/外键/审计字段可标为不可数 |
| RET | 聚合的 `ret`，默认 1 | 有子实体时人工调为 2+ |

**"一类功能分增删改查"不影响 ILF 数量**：会员管理下的会员新增/修改/删除/导出/导入，仍然是**一个** ILF（会员），只是挂多个 EI/EO/EQ 事务。这条是我们和甲方争过的核心口径，写在 `FPA-RULES.md`。

### 4.2 事务功能

| 用例 action | FP 类型 | 判定依据 |
|---|---|---|
| CREATE / UPDATE / DELETE / APPROVE / IMPORT | **EI** | 改变系统内部数据 |
| QUERY | **EQ** | 只取数不加工，无派生数据 |
| STAT / EXPORT / PRINT / REPORT | **EO** | 有计算、汇总、格式转换、派生数据 |
| DET | `elements` 拆分计数；EI 为空时退回聚合字段数（取最多 14 个） | 界面上真正出现/收发的字段 |
| FTR | 1（自身）+ `refAggregates` 数量 | 引用了几个 ILF/EIF |

### 4.3 复杂度与权重

标准 IFPUG 3×3 矩阵（`FpaCalculator`）：

- 数据功能：DET {1-19, 20-50, 51+} × RET {1, 2-5, 6+} → 低 7 / 中 10 / 高 15
- 事务功能：DET {1-4, 5-15, 16+} × FTR {0-1, 2-3, 4+} → EI 3/4/6，EO 4/5/7，EQ 3/4/6

### 4.4 复用与调整

```
FP_adj = weight × RUF          RUF: 新开发 1.0 / 改造 0.6 / 复用 0.2
UFP    = Σ FP（未加权）
UFP_w  = Σ FP_adj
VAF    = 0.65 + 0.01 × TDI     （TDI=0 视为未评估 → VAF=1.0，不做调整）
AFP    = UFP_w × VAF
人时   = AFP × 生产率（默认 8 人时/FP）
人日   = 人时 ÷ 每日工时（默认 8）
报价   = 人日 × 人日单价 × (1 + 风险缓冲)
```

`TDI = 0 → VAF = 1.0` 这条是刻意的：直接套公式会得到 0.65，等于凭空打七折。宁可"不做调整"也不要"静默低估"。

## 5. 门禁（`GuardrailEngine`，GR01~GR12）

只报两类问题：**会系统性影响 FP 的**，和**评审一定会问的**。

| 编号 | 级别 | 规则 | 为什么值得拦 |
|---|---|---|---|
| GR01 | ERROR | 项目至少 1 个 ILF | 没有数据功能说明这不是一个信息系统 |
| GR02 | ERROR | EI 必须 FTR ≥ 1 | 不碰任何数据的"新增"通常是伪事务 |
| GR03 | ERROR/WARN | 聚合必须有字段；DET 过大要核对 | DET 直接决定复杂度档位 |
| GR04 | WARN | 事务要有界面/报文字段 | DET=0 的事务几乎必然低估计数 |
| GR05 | ERROR | 每个 ILF 至少 1 个事务读写 | 没人读写的逻辑文件是设计幻觉 |
| GR06 | WARN | 单 ILF 事务数 2~8 | 过少疑漏登，过多疑过度拆分 |
| GR07 | WARN | 名称含统计/汇总/导出语义应为 EO | EQ 与 EO 差一档权重，最常被评审挑 |
| GR08 | ERROR | EIF 不得被 UPDATE/DELETE 引用 | 外部数据只能读（CREATE/IMPORT 属落地，允许） |
| GR09 | WARN | 跨上下文同名聚合 | 可能概念重复，导致 ILF 多计 |
| GR10 | WARN | 需求必须归属上下文 | 断了追溯链，评审必问"这条落在哪" |
| GR11 | INFO | 值对象/技术实体不应计入 FPA | 审计字段、日志表、中间表 |
| GR12 | WARN | 0 < TDI ≤ 70 | 极端打分通常意味着没认真评 |

门禁不是"卡住不让提交"，是**把争议点提前暴露成待办**。`readyForReview = (errors == 0)`。

## 6. 命名（`Naming`）

三段式：**业务词典 > 拼音 > 去重**。

- 词典命中：捐赠单 → `donation_order`，物资库存 → `material_stock`，预警报表 → `warning_report`
- 未命中：受助对象 → `recipient`（词典），批次号 → `batch_no`
- 完全不认识：走拼音 `lian_xi_fang_shi`（可读性差但可用，且能一眼看出"这里该补词典"）

单字后缀（单/表/库/号/码/价/量）单独一张表，否则 `捐赠单` 会拼成 `juan_zeng_dan`。

## 7. 部署形态与演进

当前：单 jar（内嵌 Tomcat + H2 文件库 + 打包好的前端静态资源），`java -jar` 即用。

演进到团队可用，只差三件事（都不需要改业务代码）：

1. H2 → PostgreSQL（改 `application.yml` + 加驱动），用 `export/ddl` 初始化。
2. 加账号与权限（Spring Security + 项目成员表），`Project` 加 `ownerId`。
3. Docker Compose：`app` + `db` + `nginx`（nginx 托管前端静态资源并反代 `/api`）。