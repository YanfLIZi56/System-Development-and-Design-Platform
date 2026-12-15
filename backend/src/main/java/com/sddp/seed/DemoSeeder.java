package com.sddp.seed;

import com.sddp.domain.*;
import com.sddp.engine.DerivationService;
import com.sddp.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 示例数据：市红十字会捐赠物资管理系统。
 *
 * <p>作用不是"演示好看"，而是给三个问题提供活体答案：
 * <ol>
 *   <li>聚合根 → ILF 的口径到底怎么落到具体表上；</li>
 *   <li>用例 → 事务的口径怎么避免按接口计数；</li>
 *   <li>三套视图在真实数据上读起来是什么样。</li>
 * </ol>
 * 只在库为空时执行，不影响正常使用。
 */
@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class DemoSeeder implements CommandLineRunner {

    private final ProjectRepository projectRepo;
    private final RequirementRepository reqRepo;
    private final BoundedContextModelRepository ctxRepo;
    private final AggregateModelRepository aggRepo;
    private final FieldDefRepository fieldRepo;
    private final UseCaseModelRepository useCaseRepo;
    private final EstimationParamRepository paramRepo;
    private final DerivationService derivationService;

    @Override
    @Transactional
    public void run(String... args) {
        if (projectRepo.count() > 0) {
            return;
        }
        log.info("首次启动，写入示例项目：市红十字会捐赠物资管理系统");

        Project p = new Project();
        p.setName("市红十字会捐赠物资管理系统");
        p.setClient("XX市红十字会");
        p.setVersion("V1.0");
        p.setDescription("面向捐赠受理、物资管理、发放管理与查询统计的一体化系统");
        p.setScope("覆盖捐赠受理、物资管理、发放管理、查询统计四个模块，含 Web 管理端与后台定时任务；不含移动端 App，不含硬件采购。");
        p.setOutOfScope("不含第三方财务系统接口开发（按只读 EIF 估算）；不含历史数据迁移的人工核对工时。");
        projectRepo.save(p);
        Long pid = p.getId();

        EstimationParam param = new EstimationParam();
        param.setProjectId(pid);
        param.setGsc("2,1,3,1,2,3,3,3,3,1,1,1,1,2");
        paramRepo.save(param);

        // ---------------- 需求基线 ----------------
        req(pid, "REQ-001", "捐赠登记", "工作人员登记捐赠单，录入捐赠人、联系方式、物资明细与金额，支持暂存后提交审核。", "捐赠受理", "PRD", 1L);
        req(pid, "REQ-002", "捐赠审核与证书", "审核通过后生成捐赠编号并打印捐赠证书；审核不通过需填写退回原因。", "捐赠受理", "PRD", 1L);
        req(pid, "REQ-003", "物资库存管理", "按物资分类查询库存余量，支持按批次查看；库存低于阈值需预警。", "物资管理", "PRD", 2L);
        req(pid, "REQ-004", "物资发放", "登记物资发放，记录受助对象与签收信息，扣减库存。", "发放管理", "PRD", 3L);
        req(pid, "REQ-005", "受助对象管理", "登记受助对象信息并提交审核，审核通过后可被发放单引用。", "发放管理", "PRD", 3L);
        req(pid, "REQ-006", "捐赠查询与统计", "按多条件查询捐赠记录；按月统计捐赠金额与物资数量并导出汇总表。", "查询统计", "CLIENT", 4L);
        req(pid, "REQ-007", "财务凭证对账", "每日定时拉取财务系统凭证，与捐赠收入对账，失败可重试。", "数据接口", "PRESALE", 5L);

        // ---------------- 限界上下文 ----------------
        Long c1 = ctx(pid, "捐赠受理", "捐赠单的登记、审核与证书发放", "CORE", "FULL_DDD", "捐赠受理人员、审核人员", 0);
        Long c2 = ctx(pid, "物资管理", "物资库存维护与预警", "CORE", "FULL_DDD", "仓库管理员", 1);
        Long c3 = ctx(pid, "发放管理", "受助对象与物资发放", "CORE", "FULL_DDD", "发放经办人", 2);
        Long c4 = ctx(pid, "查询统计", "面向管理层的查询与统计报表", "SUPPORTING", "CRUD", "管理人员", 3);
        Long c5 = ctx(pid, "数据接口", "与外部财务系统的数据交换", "SUPPORTING", "CRUD", "系统管理员", 4);

        // ---------------- 聚合与字段 ----------------
        Long a1 = agg(pid, c1, "捐赠单", "AGGREGATE", "一次捐赠行为的业务凭证", "捐赠单审核通过后不可修改\n捐赠金额必须大于 0", 1, false, 0,
                "捐赠单号", "捐赠人姓名", "联系方式", "捐赠类型", "物资名称", "规格型号", "数量", "金额", "捐赠日期", "经办人", "审核状态", "备注");
        Long a2 = agg(pid, c1, "捐赠人档案", "AGGREGATE", "捐赠人的基本信息与历史累计", "证件号唯一\n累计金额由捐赠单汇总得出", 1, false, 1,
                "捐赠人编号", "姓名", "证件类型", "证件号", "联系电话", "联系地址", "单位名称", "累计捐赠次数", "累计金额", "登记日期");
        Long a3 = agg(pid, c2, "物资库存", "AGGREGATE", "按批次管理的物资存量", "出库数量不得超过当前库存\n库存低于预警阈值需告警", 1, false, 2,
                "物资编号", "物资名称", "分类", "规格型号", "计量单位", "批次号", "入库数量", "出库数量", "当前库存", "存放位置", "效期", "预警阈值");
        Long a4 = agg(pid, c3, "物资发放单", "AGGREGATE", "一次发放行为的业务凭证", "发放数量不得超过库存\n签收后不可撤销", 1, false, 3,
                "发放单号", "受助对象", "发放日期", "物资明细", "数量", "发放人", "签收人", "签收时间", "状态", "经办部门");
        Long a5 = agg(pid, c3, "受助对象", "AGGREGATE", "受助人档案", "证件号唯一\n审核通过后才能被发放单引用", 1, false, 4,
                "对象编号", "姓名", "证件号", "联系电话", "家庭住址", "困难类型", "所属区域", "审核状态", "登记日期");
        Long a6 = agg(pid, c5, "财务凭证", "EXTERNAL", "财务系统凭证，本系统只读", "本系统不得修改凭证数据", 1, true, 5,
                "凭证号", "凭证日期", "摘要", "科目编码", "借方金额", "贷方金额", "制单人", "审核状态");

        // ---------------- 用例 ----------------
        uc(pid, a1, "新增捐赠单", "CREATE", "捐赠受理人员", "登记捐赠信息并写入库存", "捐赠单号,捐赠人姓名,联系方式,捐赠类型,物资名称,规格型号,数量,金额,捐赠日期,备注", null, 0);
        uc(pid, a1, "审核捐赠单", "APPROVE", "审核人员", "单级审核，通过后锁定并生成编号", "捐赠单号,审核意见,审核结论,审核人,审核时间,退回原因", null, 1);
        uc(pid, a1, "打印捐赠证书", "PRINT", "捐赠受理人员", "按模板生成证书并打印，含编号规则计算", "证书编号,捐赠人,捐赠金额,物资明细,捐赠日期,印章位置,份数,打印时间", String.valueOf(a2), 2);
        uc(pid, a1, "查询捐赠记录", "QUERY", "捐赠受理人员", "按多条件检索捐赠记录", "捐赠单号,捐赠人,捐赠日期起,捐赠日期止,物资名称,金额区间,审核状态,分页参数", null, 3);
        uc(pid, a2, "登记捐赠人", "CREATE", "捐赠受理人员", "首次捐赠时建立捐赠人档案", "捐赠人编号,姓名,证件类型,证件号,联系电话,联系地址,单位名称", null, 4);
        uc(pid, a2, "查询捐赠人档案", "QUERY", "捐赠受理人员", "按姓名/证件号检索捐赠人", "姓名,证件号,联系电话,累计捐赠次数,累计金额,登记日期,分页参数", null, 5);
        uc(pid, a3, "物资入库登记", "CREATE", "仓库管理员", "登记入库并更新库存", "物资编号,物资名称,分类,规格型号,批次号,入库数量,存放位置,效期", null, 6);
        uc(pid, a3, "物资库存查询", "QUERY", "仓库管理员", "多条件组合查询库存", "物资名称,分类,规格型号,批次号,当前库存,存放位置,效期", null, 7);
        uc(pid, a3, "库存预警报表", "STAT", "仓库管理员", "按阈值筛选并计算缺口建议量", "物资名称,分类,当前库存,预警阈值,缺口数量,建议采购量,统计月份,汇总行", null, 8);
        uc(pid, a4, "物资发放登记", "CREATE", "发放经办人", "登记发放并扣减库存", "发放单号,受助对象,发放日期,物资明细,数量,发放人,签收人,签收时间", String.valueOf(a3) + "," + a5, 9);
        uc(pid, a4, "查询发放记录", "QUERY", "发放经办人", "按对象/日期检索发放记录", "发放单号,受助对象,发放日期,物资名称,数量,签收人,状态,分页参数", null, 10);
        uc(pid, a5, "登记受助对象", "CREATE", "发放经办人", "登记受助对象并提交审核", "对象编号,姓名,证件号,联系电话,家庭住址,困难类型,所属区域", null, 11);
        uc(pid, a5, "受助对象审核", "APPROVE", "审核人员", "审核受助资格", "对象编号,审核结论,审核意见,审核人,审核时间", null, 12);
        uc(pid, a1, "捐赠统计月报", "STAT", "管理人员", "按月汇总并生成同比分析", "统计月份,捐赠笔数,捐赠金额,物资类别,数量小计,折价金额,同比增幅,汇总行,制表人", String.valueOf(a3), 13);
        uc(pid, a1, "捐赠记录导出", "EXPORT", "管理人员", "按查询条件导出明细", "捐赠单号,捐赠人,捐赠金额,捐赠日期,物资名称,导出格式,导出范围", null, 14);
        uc(pid, a6, "凭证同步任务", "CREATE", "系统管理员", "定时拉取财务凭证并落地对账", "批次号,同步时间,凭证数量,成功数,失败数,错误信息,执行状态",
                null, 15);

        derivationService.derive(pid);
        log.info("示例项目写入完成：聚合 {} 个，用例 {} 个", aggRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size(),
                useCaseRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
    }

    private void req(Long pid, String code, String title, String detail, String module, String source, Long ctxId) {
        Requirement r = new Requirement();
        r.setProjectId(pid);
        r.setCode(code);
        r.setTitle(title);
        r.setDetail(detail);
        r.setModule(module);
        r.setSource(source);
        r.setStatus("CONFIRMED");
        r.setContextId(null); // 上下文 ID 在建完上下文后回填
        r.setSeq(reqRepo.findByProjectIdOrderBySeqAscIdAsc(pid).size());
        r.setPriority("P1");
        r.setEvidence("人工录入示例需求");
        r.setConfidence(1.0);
        reqRepo.save(r);
    }

    private Long ctx(Long pid, String name, String desc, String type, String track, String actors, int seq) {
        BoundedContextModel c = new BoundedContextModel();
        c.setProjectId(pid);
        c.setName(name);
        c.setDescription(desc);
        c.setType(type);
        c.setTrack(track);
        c.setActors(actors);
        c.setSeq(seq);
        Long id = ctxRepo.save(c).getId();
        // 回填需求归属
        reqRepo.findByProjectIdOrderBySeqAscIdAsc(pid).stream()
                .filter(r -> name.equals(r.getModule()) && r.getContextId() == null)
                .forEach(r -> {
                    r.setContextId(id);
                    reqRepo.save(r);
                });
        return id;
    }

    private Long agg(Long pid, Long ctxId, String name, String kind, String desc, String invariants,
                     int ret, boolean external, int seq, String... fields) {
        AggregateModel a = new AggregateModel();
        a.setProjectId(pid);
        a.setContextId(ctxId);
        a.setName(name);
        a.setKind(kind);
        a.setDescription(desc);
        a.setInvariants(invariants);
        a.setRet(ret);
        a.setExternal(external);
        a.setCountable(!"VO".equals(kind));
        a.setSeq(seq);
        Long id = aggRepo.save(a).getId();
        int i = 0;
        for (String f : fields) {
            FieldDef fd = new FieldDef();
            fd.setOwnerType("AGGREGATE");
            fd.setOwnerId(id);
            fd.setName(f);
            fd.setMeaning(f);
            fd.setDataType(typeOf(f));
            fd.setCountable(true);
            fd.setRequired(i < 3);
            fd.setSeq(i++);
            fieldRepo.save(fd);
        }
        return id;
    }

    private void uc(Long pid, Long aggId, String name, String action, String actors, String desc,
                    String elements, String refs, int seq) {
        UseCaseModel u = new UseCaseModel();
        u.setProjectId(pid);
        u.setAggregateId(aggId);
        u.setCode("UC-" + String.format("%03d", seq + 1));
        u.setName(name);
        u.setAction(action);
        u.setKind(com.sddp.engine.Naming.kindOf(action));
        u.setFpType(com.sddp.engine.Naming.fpTypeOf(action));
        u.setActors(actors);
        u.setDescription(desc);
        u.setElements(elements);
        u.setRefAggregates(refs);
        u.setSeq(seq);
        useCaseRepo.save(u);
    }

    private String typeOf(String f) {
        if (f.matches(".*(金额|价格|数量|库存|阈值|金额|次数).*")) {
            return "DECIMAL(18,2)";
        }
        if (f.matches(".*(日期|时间).*")) {
            return "TIMESTAMP";
        }
        if (f.matches(".*(状态|类型|类别|单位).*")) {
            return "VARCHAR(32)";
        }
        if (f.matches(".*(备注|说明|明细|内容|地址).*")) {
            return "VARCHAR(500)";
        }
        return "VARCHAR(64)";
    }
}