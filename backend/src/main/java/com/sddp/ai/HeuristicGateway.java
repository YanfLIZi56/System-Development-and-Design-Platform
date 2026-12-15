package com.sddp.ai;

import com.sddp.engine.Naming;
import com.sddp.engine.model.DesignDraft;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 离线规则通道：不依赖任何模型，用中文需求文本的结构特征做抽取。
 *
 * <p>它不是"降级方案"，而是<b>基线</b>：任何时候都能跑通、结果可复现、可单测。
 * 大模型通道的效果要拿它做对照，才知道钱花得值不值。
 *
 * <p>四步：
 * <ol>
 *   <li>切需求条目：识别「一、二、」章节标题与编号行；</li>
 *   <li>抽业务实体：识别「XX单 / XX档案 / XX库存」等业务名词；</li>
 *   <li>绑动作：同一行里的动词绑到该行出现的实体上，生成用例；</li>
 *   <li>补字段：按实体后缀套模板 + 抽取文本中出现的字段候选。</li>
 * </ol>
 */
@Slf4j
@Component
public class HeuristicGateway implements AiGateway {

    @Override
    public String mode() {
        return "HEURISTIC";
    }

    @Override
    public boolean available() {
        return true;
    }

    /** 章节标题：一、 第一章 【xxx】 1. xxx： */
    private static final Pattern HEADER_CN = Pattern.compile("^\\s*(?:[一二三四五六七八九十]+[、.．]|第[一二三四五六七八九十]+[章节部分]|[（(][一二三四五六七八九十]+[)）])\\s*(.{2,20})$");
    private static final Pattern HEADER_HASH = Pattern.compile("^\\s*#{1,4}\\s*(.{2,20})$");
    private static final Pattern HEADER_BRACKET = Pattern.compile("^\\s*[【\\[](.{2,20})[】\\]]\\s*$");
    private static final Pattern NUM_LINE = Pattern.compile("^\\s*(?:\\d+[.、)）]|[-*·])\\s*(.+)$");

    /** 业务名词后缀：命中这些词才算业务对象（不是所有名词都要建类） */
    private static final String[] SUFFIX = {
            "单据", "订单", "申请单", "审批单", "明细表", "信息表", "档案", "台账", "清单", "计划",
            "任务", "工单", "合同", "凭证", "报表", "目录", "资料", "模板", "规则", "账号", "账户",
            "项目", "课程", "商品", "物资", "库存", "字典", "公告", "预约", "证书", "对象", "记录", "单"
    };

    /** 业务实体：名词 + 业务后缀（前缀可为 0，便于识别「库存」「物资」这类裸名词） */
    private static final Pattern ENTITY = Pattern.compile(
            "([\\u4e00-\\u9fa5]{0,6}(?:" + String.join("|", SUFFIX) + "))");

    /** 明显不是实体的词 */
    private static final Set<String> ENTITY_STOP = Set.of(
            "系统信息", "基本资料", "相关信息", "详细信息", "基础信息", "统计报表", "查询记录",
            "操作记录", "系统日志", "数据字典", "功能清单", "需求清单", "基本信息", "其他信息");

    /** 字段级名词，不是业务对象（否则每个字段都会被当成聚合根） */
    private static final Set<String> FIELD_STOP = Set.of(
            "分类", "名称", "状态", "数量", "金额", "日期", "编号", "备注", "人员", "时间",
            "规格", "型号", "单位", "地址", "电话", "姓名", "内容", "原因", "记录", "信息",
            "明细", "数据", "条件", "结果", "情况", "类型", "区域", "位置", "批次", "效期",
            "来源", "方式", "序号", "总数", "合计", "报表", "清单");

    /** 角色词：出现在实体前面时一律剥掉，否则会得到「仓库管理员登记物资」这种假实体 */
    private static final String[] ROLE_PREFIX = {
            "仓库管理员", "系统管理员", "发放经办人", "业务经办人", "经办人员", "审核人员", "审批人员",
            "工作人员", "管理人员", "业务人员", "财务人员", "操作人员", "普通用户",
            "管理员", "经办人", "审核人", "审批人", "申请人", "负责人", "操作员", "用户", "客户"
    };

    /**
     * 名词中间出现的动作词：实体一定在动作词之后（「批次查询物资」→「物资」）。
     * 这里只放<b>不会歧义为名词</b>的动词——「记录 / 管理 / 统计」既是动词也是名词，放进来会把「捐赠记录」吃掉。
     */
    private static final String[] MID_VERB = {
            "登记", "录入", "填写", "新增", "修改", "删除", "查询", "查看", "提交", "审核", "审批",
            "打印", "扣减", "生成", "选择", "导出", "导入", "暂存", "维护", "设置", "分配", "绑定",
            "提交", "校验", "计算", "触发", "抓取", "拉取"
    };

    @Override
    public DesignDraft draft(String text, String projectName) {
        DesignDraft d = new DesignDraft();
        if (text == null || text.isBlank()) {
            d.risks.add("需求文本为空，无法抽取");
            return d;
        }
        String[] rawLines = text.split("\\r?\\n");

        String currentModule = "通用";
        List<String> modules = new ArrayList<>();
        List<DesignDraft.Req> reqs = new ArrayList<>();
        int seq = 0;

        for (String raw : rawLines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            String header = headerOf(line);
            if (header != null) {
                currentModule = header;
                if (!modules.contains(header)) {
                    modules.add(header);
                }
                continue;
            }
            String body = stripNumbering(line);
            if (body.length() < 4) {
                continue;
            }
            seq++;
            DesignDraft.Req r = new DesignDraft.Req();
            r.code = "REQ-" + String.format("%03d", seq);
            r.title = shorten(body, 24);
            r.detail = body;
            r.module = currentModule;
            r.source = "PRD";
            r.evidence = "按行切分，命中需求陈述句（含动作或业务对象）";
            r.confidence = scoreLine(body);
            reqs.add(r);
            if (!modules.contains(currentModule)) {
                modules.add(currentModule);
            }
        }
        if (reqs.isEmpty()) {
            // 整段没有换行的情况，按句号切
            int i = 0;
            for (String s : text.split("[。；;]")) {
                String body = s.trim();
                if (body.length() < 4) {
                    continue;
                }
                DesignDraft.Req r = new DesignDraft.Req();
                r.code = "REQ-" + String.format("%03d", ++i);
                r.title = shorten(body, 24);
                r.detail = body;
                r.module = currentModule;
                r.evidence = "按句切分";
                r.confidence = scoreLine(body);
                reqs.add(r);
            }
            if (!modules.contains(currentModule)) {
                modules.add(currentModule);
            }
        }
        d.requirements.addAll(reqs);

        // 实体别名合并：短词并入被它包含的最长词（防高估，也避免「物资」「库存」「物资库存」三个聚合）
        Map<String, String> alias = buildAlias(reqs);

        // ---------- 上下文 ----------
        for (String m : modules) {
            DesignDraft.Ctx c = new DesignDraft.Ctx();
            c.name = m;
            c.description = m + "相关业务";
            c.type = modules.indexOf(m) == 0 ? "CORE" : "SUPPORTING";
            c.track = "FULL_DDD";
            c.actors = guessActors(m);
            c.evidence = "由需求章节标题识别";
            d.contexts.add(c);
        }

        // ---------- 实体 ----------
        Map<String, DesignDraft.Agg> aggMap = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> ctxVotes = new HashMap<>();
        for (DesignDraft.Req r : reqs) {
            for (Hit h : entityHits(r.detail)) {
                if (isFieldMention(r.detail, h)) {
                    continue; // 「物资名称」只是字段引用，不参与归属投票
                }
                String ent = alias.getOrDefault(h.name, h.name);
                ctxVotes.computeIfAbsent(ent, k -> new LinkedHashMap<>()).merge(r.module, 1, Integer::sum);
            }
            for (String raw : entitiesOf(r.detail)) {
                String ent = alias.getOrDefault(raw, raw);
                ctxVotes.computeIfAbsent(ent, k -> new LinkedHashMap<>()).merge(r.module, 1, Integer::sum);
                DesignDraft.Agg agg = aggMap.computeIfAbsent(ent, k -> {
                    DesignDraft.Agg a = new DesignDraft.Agg();
                    a.name = k;
                    a.contextName = r.module;
                    a.description = r.module + "模块的业务对象";
                    a.kind = "AGGREGATE";
                    a.evidence = "需求文本中出现业务名词「" + k + "」";
                    a.confidence = raw.equals(k) ? 0.75 : 0.65;
                    a.fields.addAll(templateFields(k));
                    return a;
                });
                agg.fields.addAll(fieldsFromText(r.detail));
            }
        }
        for (DesignDraft.Agg a : aggMap.values()) {
            // 归属上下文按"出现次数最多"投票，而不是第一次出现的位置
            Map<String, Integer> votes = ctxVotes.get(a.name);
            if (votes != null && !votes.isEmpty()) {
                a.contextName = votes.entrySet().stream()
                        .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(a.contextName);
            }
            a.fields = new ArrayList<>(new LinkedHashSet<>(a.fields));
            if (a.fields.size() > 18) {
                a.fields = new ArrayList<>(a.fields.subList(0, 18));
            }
            a.invariants = List.of(a.name + "编号全局唯一", a.name + "状态只能按业务规则流转");
        }
        d.aggregates.addAll(aggMap.values());

        // ---------- 用例 ----------
        // 位置绑定：动词只绑它后面最近的那个业务对象，不做整行笛卡尔积
        Set<String> seen = new HashSet<>();
        for (DesignDraft.Req r : reqs) {
            List<Hit> hits = entityHits(r.detail);
            if (hits.isEmpty()) {
                continue;
            }
            List<String[]> pairs = bindActions(r.detail, hits);
            if (pairs.isEmpty()) {
                // 没有位置关系可用时退回整行绑定，至少不丢需求
                for (Hit h : hits) {
                    for (String act : Naming.detectActions(r.detail).keySet()) {
                        pairs.add(new String[]{h.name, act});
                    }
                }
            }
            for (String[] pair : pairs) {
                String ent = alias.getOrDefault(pair[0], pair[0]);
                String act = pair[1];
                DesignDraft.Agg agg = aggMap.get(ent);
                if (agg == null) {
                    continue;
                }
                if (!seen.add(ent + "|" + act)) {
                    continue;
                }
                d.useCases.add(useCase(ent, act, r, agg));
            }
        }
        // 保障最小可用：每个实体至少有一个写操作与一个查询
        for (DesignDraft.Agg agg : aggMap.values()) {
            boolean hasWrite = d.useCases.stream().anyMatch(u -> u.aggregateName.equals(agg.name)
                    && !"QUERY".equals(u.action) && !"EXPORT".equals(u.action) && !"STAT".equals(u.action));
            boolean hasQuery = d.useCases.stream().anyMatch(u -> u.aggregateName.equals(agg.name) && "QUERY".equals(u.action));
            if (!hasWrite) {
                d.useCases.add(synthetic(agg, "CREATE", "新增" + agg.name, "实体无写操作，按最小可用补全（需人工确认）"));
            }
            if (!hasQuery) {
                d.useCases.add(synthetic(agg, "QUERY", "查询" + agg.name, "实体无查询入口，按最小可用补全（需人工确认）"));
            }
        }

        // ---------- 冲突与假设 ----------
        detectDuplicates(reqs, d);
        d.assumptions.add("字段清单由需求文本 + 实体类型模板推导，需与数据字典核对后定稿");
        if (!alias.isEmpty()) {
            d.assumptions.add("已按包含关系合并同义实体 " + alias.size() + " 处（如 " + alias.entrySet().iterator().next().getKey()
                    + " → " + alias.values().iterator().next() + "），合并后仍按一个 ILF 计，避免高估");
        }
        d.assumptions.add("每个实体按业务对象建模为一个聚合，跨实体引用按 FTR 计");
        d.assumptions.add("未在需求中出现的操作（如删除）不默认计入功能点，避免高估");
        d.risks.add("需求文本存在口语化描述，边界判定（聚合根/事务合并）需人工裁决");
        long lowConf = reqs.stream().filter(r -> r.confidence < 0.6).count();
        if (lowConf > 0) {
            d.risks.add("有 " + lowConf + " 条需求置信度偏低（缺少明确动作或对象），建议对照原文复核");
        }
        long noActor = d.contexts.stream().filter(c -> c.actors == null || c.actors.isBlank()).count();
        if (noActor > 0) {
            d.risks.add("有 " + noActor + " 个模块未识别到使用角色，客户视图会显示为「业务人员」");
        }
        return d;
    }

    // ---------------- 内部工具 ----------------

    /** 文本中的一个实体命中（带位置，用于把动词绑到最近的对象） */
    private record Hit(String name, int start, int end) {
    }

    private List<Hit> entityHits(String text) {
        List<Hit> out = new ArrayList<>();
        Matcher m = ENTITY.matcher(text);
        while (m.find()) {
            String e = normalizeEntity(m.group(1));
            if (e == null) {
                continue;
            }
            int start = m.start(1) + Math.max(0, m.group(1).length() - e.length());
            out.add(new Hit(e, start, m.end(1)));
        }
        return out;
    }

    private static final String[][] ACTIONS = {
            {"新增", "CREATE"}, {"添加", "CREATE"}, {"登记", "CREATE"}, {"录入", "CREATE"}, {"提交", "CREATE"},
            {"修改", "UPDATE"}, {"编辑", "UPDATE"}, {"变更", "UPDATE"},
            {"删除", "DELETE"}, {"作废", "DELETE"},
            {"审核", "APPROVE"}, {"审批", "APPROVE"}, {"复核", "APPROVE"},
            {"查询", "QUERY"}, {"查看", "QUERY"}, {"检索", "QUERY"},
            {"导出", "EXPORT"}, {"统计", "STAT"}, {"汇总", "STAT"}, {"打印", "PRINT"}, {"导入", "IMPORT"}
    };

    /** 动词后面紧跟这些字，说明在说"人"而不是"事"（审核人员 ≠ 审核捐赠单） */
    private static final String ACTOR_TAIL = "人员员部门岗角色工";

    /**
     * 把动词绑到最近的业务对象：优先往后找（登记<b>捐赠单</b>），找不到再往前找（<b>捐赠单</b>导出）。
     * 这一条规则就能砍掉大部分"同一行动词 × 全部实体"的噪声用例。
     */
    private List<String[]> bindActions(String text, List<Hit> hits) {
        List<String[]> pairs = new ArrayList<>();
        for (String[] tok : ACTIONS) {
            int idx = text.indexOf(tok[0]);
            while (idx >= 0) {
                int end = idx + tok[0].length();
                boolean actorMention = end < text.length() && ACTOR_TAIL.indexOf(text.charAt(end)) >= 0;
                if (!actorMention && "提交".equals(tok[0])) {
                    actorMention = true; // 「提交审核」是状态，不是一个事务
                }
                if (!actorMention && ("审核".equals(tok[0]) || "审批".equals(tok[0]))) {
                    actorMention = idx >= 2 && "提交".equals(text.substring(idx - 2, idx));
                }
                if (!actorMention) {
                    Hit best = null;
                    for (Hit h : hits) {
                        if (h.start < end || isFieldMention(text, h)) {
                            continue;
                        }
                        if (best == null || h.start < best.start) {
                            best = h;
                        }
                    }
                    if (best == null) {
                        for (Hit h : hits) {
                            if (h.end <= idx && !isFieldMention(text, h) && (best == null || h.end > best.end)) {
                                best = h;
                            }
                        }
                    }
                    if (best != null) {
                        pairs.add(new String[]{best.name, tok[1]});
                    }
                }
                idx = text.indexOf(tok[0], end);
            }
        }
        return pairs;
    }

    /** 「物资名称」「捐赠人姓名」这类是字段引用，不是一次业务事务 */
    private boolean isFieldMention(String text, Hit h) {
        String tail = text.substring(h.end(), Math.min(text.length(), h.end() + 2));
        return tail.startsWith("名称") || tail.startsWith("编号") || tail.startsWith("数量") || tail.startsWith("日期")
                || tail.startsWith("类型") || tail.startsWith("规格") || tail.startsWith("单位") || tail.startsWith("地址")
                || tail.startsWith("电话") || tail.startsWith("金额") || tail.startsWith("状态") || tail.startsWith("信息");
    }

    private DesignDraft.Uc useCase(String ent, String act, DesignDraft.Req r, DesignDraft.Agg agg) {
        DesignDraft.Uc u = new DesignDraft.Uc();
        u.name = verbOf(act) + ent;
        u.aggregateName = ent;
        u.action = act;
        u.description = r.detail;
        u.actors = guessActors(r.module);
        u.elements = new ArrayList<>(agg.fields.subList(0, Math.min(agg.fields.size(), act.equals("QUERY") ? 8 : 10)));
        u.refs = new ArrayList<>();
        u.evidence = "需求 " + r.code + " 命中动词「" + verbOf(act) + "」+ 对象「" + ent + "」";
        u.confidence = 0.8;
        return u;
    }

    private DesignDraft.Uc synthetic(DesignDraft.Agg agg, String act, String name, String evidence) {
        DesignDraft.Uc u = new DesignDraft.Uc();
        u.name = name;
        u.aggregateName = agg.name;
        u.action = act;
        u.description = evidence;
        u.actors = "业务人员";
        u.elements = new ArrayList<>(agg.fields.subList(0, Math.min(agg.fields.size(), 8)));
        u.evidence = evidence;
        u.confidence = 0.5;
        return u;
    }

    private String headerOf(String line) {
        Matcher m = HEADER_BRACKET.matcher(line);
        if (m.matches()) {
            return m.group(1).trim();
        }
        m = HEADER_HASH.matcher(line);
        if (m.matches()) {
            return m.group(1).trim();
        }
        m = HEADER_CN.matcher(line);
        if (m.matches()) {
            String h = m.group(1).trim();
            // 章节标题通常不含标点与长句，且不以句号结尾
            if (h.length() <= 12 && !h.matches(".*[。；;，,].*")) {
                return h;
            }
        }
        // "模块名：" 独占一行
        if (line.endsWith("：") || line.endsWith(":")) {
            String h = line.substring(0, line.length() - 1).trim();
            if (h.length() >= 2 && h.length() <= 12) {
                return h;
            }
        }
        return null;
    }

    private String stripNumbering(String line) {
        Matcher m = NUM_LINE.matcher(line);
        return m.matches() ? m.group(1).trim() : line;
    }

    /**
     * 短实体并入「包含它的最长实体」，避免同一业务对象被数成多个聚合（这是 FPA 高估的最大来源）。
     */
    private Map<String, String> buildAlias(List<DesignDraft.Req> reqs) {
        Map<String, Integer> freq = new LinkedHashMap<>();
        for (DesignDraft.Req r : reqs) {
            for (String e : entitiesOf(r.detail)) {
                freq.merge(e, 1, Integer::sum);
            }
        }
        List<String> keys = new ArrayList<>(freq.keySet());
        keys.sort((a, b) -> b.length() - a.length());
        List<String> kept = new ArrayList<>();
        Map<String, String> alias = new HashMap<>();
        for (String k : keys) {
            String parent = null;
            for (String p : kept) {
                if (p.equals(k)) {
                    continue;
                }
                boolean suffixMerge = p.endsWith(k) && p.length() - k.length() <= 3;
                boolean prefixMerge = p.startsWith(k) && p.length() - k.length() <= 2;
                // 「捐赠记录」其实是捐赠单的查询视图，不该单独算一个 ILF
                boolean ledgerMerge = k.endsWith("记录") && p.startsWith(k.substring(0, k.length() - 2));
                if (suffixMerge || prefixMerge || ledgerMerge) {
                    parent = p;
                    break;
                }
            }
            if (parent == null) {
                kept.add(k);
            } else {
                alias.put(k, parent);
            }
        }
        return alias;
    }

    private List<String> entitiesOf(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = ENTITY.matcher(text);
        while (m.find()) {
            String e = normalizeEntity(m.group(1));
            if (e == null) {
                continue;
            }
            if (!out.contains(e)) {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * 把「仓库管理员登记物资」「按分类」「于预警阈值时生成库存」这类脏片段洗成业务名词。
     *
     * <p>顺序很重要：先剥角色（谁）、再剥动词（做什么）、最后才判断长度，
     * 否则「登记物资」会因为长度合格而被留下，反倒把动词混进聚合名。
     */
    private String normalizeEntity(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        // 0) 任何位置出现的角色词都剥掉（「审核人员对捐赠单」→「对捐赠单」）
        s = afterAny(s, ROLE_PREFIX);
        // 1) 中间出现的动作词，实体一定在它之后（「批次查询物资」→「物资」）
        s = afterAny(s, MID_VERB);
        // 2) 介词/连词同样截断（「对捐赠单」→「捐赠单」）
        s = afterAnyChars(s, "对把将按于向给经由被让使");
        // 3) 循环剥句首虚词与句尾语气词
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String r : ROLE_PREFIX) {
                if (s.startsWith(r) && s.length() > r.length()) {
                    s = s.substring(r.length());
                    changed = true;
                }
            }
            for (String v : MID_VERB) {
                if (s.startsWith(v) && s.length() > v.length()) {
                    s = s.substring(v.length());
                    changed = true;
                }
            }
            if (!s.isEmpty() && "的了并将把对按其此该等和与及或".indexOf(s.charAt(0)) >= 0) {
                s = s.substring(1);
                changed = true;
            }
            if (s.endsWith("的") || s.endsWith("等") || s.endsWith("时") || s.endsWith("后")) {
                s = s.substring(0, s.length() - 1);
                changed = true;
            }
        }
        // 3) 「捐赠金额与物资」这种并列短语，实体后缀在最后一段
        for (String sep : new String[]{"与", "和", "及", "或", "、"}) {
            int idx = s.lastIndexOf(sep);
            if (idx > 0 && idx < s.length() - 1) {
                s = s.substring(idx + 1);
            }
        }
        return validEntity(s) ? s : null;
    }

    /**
     * 若 s 中（非首位）出现 tokens 里任一词，返回其最后一次出现之后的部分。
     *
     * <p>但只有"切完仍是合法业务后缀"时才切——否则「受助对象」会被介词「对」切成「象」。
     */
    private String afterAny(String s, String[] tokens) {
        int cut = -1;
        for (String t : tokens) {
            int idx = s.lastIndexOf(t);
            if (idx > 0 && idx + t.length() < s.length() && idx + t.length() > cut
                    && looksLikeEntity(s.substring(idx + t.length()))) {
                cut = idx + t.length();
            }
        }
        return cut > 0 ? s.substring(cut) : s;
    }

    private String afterAnyChars(String s, String chars) {
        int cut = -1;
        for (int i = 1; i < s.length() - 1; i++) {
            if (chars.indexOf(s.charAt(i)) >= 0 && looksLikeEntity(s.substring(i + 1))) {
                cut = i + 1;
            }
        }
        return cut > 0 ? s.substring(cut) : s;
    }

    /** 是否仍以业务后缀结尾（长度≥2），用于判断"切到这里还像不像业务对象" */
    private boolean looksLikeEntity(String s) {
        if (s == null || s.length() < 2) {
            return false;
        }
        for (String suf : SUFFIX) {
            if (s.endsWith(suf)) {
                return true;
            }
        }
        return false;
    }

    private boolean validEntity(String e) {
        if (e.length() < 2 || e.length() > 8) {
            return false;
        }
        if (ENTITY_STOP.contains(e) || FIELD_STOP.contains(e)) {
            return false;
        }
        if (e.matches("^[0-9A-Za-z]+$")) {
            return false;
        }
        return true;
    }

    private List<String> fieldsFromText(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?:录入|填写|包括|包含|涉及|记录)([\\u4e00-\\u9fa5A-Za-z0-9、，,/]{4,60})").matcher(text);
        while (m.find()) {
            for (String f : m.group(1).split("[、，,/]")) {
                String s = f.trim();
                if (s.length() >= 2 && s.length() <= 8 && !s.matches(".*(等|相关|信息|内容).*")) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    /** 按实体后缀套字段模板 */
    private List<String> templateFields(String name) {
        if (name.endsWith("库存")) {
            return new ArrayList<>(List.of("物资编码", "物资名称", "规格型号", "计量单位", "批次号", "当前库存", "存放位置"));
        }
        if (name.endsWith("档案") || name.endsWith("信息表") || name.endsWith("资料")) {
            return new ArrayList<>(List.of("编码", "名称", "联系方式", "联系地址", "状态", "登记日期"));
        }
        if (name.endsWith("台账") || name.endsWith("明细表") || name.endsWith("记录表")) {
            return new ArrayList<>(List.of("序号", "业务类型", "数量", "金额", "发生日期", "经办人"));
        }
        if (name.endsWith("计划") || name.endsWith("任务") || name.endsWith("工单")) {
            return new ArrayList<>(List.of("标题", "负责人", "开始日期", "结束日期", "进度", "状态"));
        }
        if (name.endsWith("表")) {
            return new ArrayList<>(List.of("统计周期", "分类", "数量", "金额", "制表人", "制表日期"));
        }
        return new ArrayList<>(List.of("编号", "名称", "申请人", "申请日期", "数量", "状态", "经办人", "备注"));
    }

    private String guessActors(String module) {
        if (module == null) {
            return "业务人员";
        }
        if (module.matches(".*(审核|审批|复核).*")) {
            return "审核人员";
        }
        if (module.matches(".*(统计|报表|分析|查询).*")) {
            return "管理人员";
        }
        if (module.matches(".*(系统|配置|权限|字典).*")) {
            return "系统管理员";
        }
        if (module.matches(".*(财务|结算|凭证).*")) {
            return "财务人员";
        }
        return "业务人员";
    }

    private String verbOf(String act) {
        return switch (act) {
            case "CREATE" -> "新增";
            case "UPDATE" -> "修改";
            case "DELETE" -> "删除";
            case "APPROVE" -> "审核";
            case "QUERY" -> "查询";
            case "EXPORT" -> "导出";
            case "STAT" -> "统计";
            case "IMPORT" -> "导入";
            case "PRINT" -> "打印";
            default -> "处理";
        };
    }

    private void detectDuplicates(List<DesignDraft.Req> reqs, DesignDraft d) {
        for (int i = 0; i < reqs.size(); i++) {
            for (int j = i + 1; j < reqs.size(); j++) {
                if (similar(reqs.get(i).detail, reqs.get(j).detail) >= 0.75) {
                    d.conflicts.add(reqs.get(i).code + " 与 " + reqs.get(j).code + " 疑似重复："
                            + shorten(reqs.get(i).title, 16));
                }
            }
        }
    }

    private double similar(String a, String b) {
        Set<String> ga = grams(a);
        Set<String> gb = grams(b);
        if (ga.isEmpty() || gb.isEmpty()) {
            return 0;
        }
        long inter = ga.stream().filter(gb::contains).count();
        return 2.0 * inter / (ga.size() + gb.size());
    }

    private Set<String> grams(String s) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i + 1 < s.length(); i++) {
            out.add(s.substring(i, i + 2));
        }
        return out;
    }

    private double scoreLine(String body) {
        double score = 0.5;
        if (!Naming.detectActions(body).isEmpty()) {
            score += 0.2;
        }
        if (!entitiesOf(body).isEmpty()) {
            score += 0.2;
        }
        if (body.length() > 12) {
            score += 0.05;
        }
        return Math.min(0.95, score);
    }

    private String shorten(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }
}