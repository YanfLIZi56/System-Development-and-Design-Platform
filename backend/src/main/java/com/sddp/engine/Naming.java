package com.sddp.engine;

import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;
import net.sourceforge.pinyin4j.format.HanyuPinyinVCharType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 命名与语义映射工具。
 *
 * <p>三件事：
 * <ol>
 *   <li>动作 → 事务类型（EI/EQ/EO），这是"用例计数"的核心映射；</li>
 *   <li>中文业务名 → 表名 / 类名 / 接口路径（内置常用业务词拼音表，未命中走兜底）；</li>
 *   <li>关键词 → 角色/模块识别，供业务视图与 AI 抽取复用。</li>
 * </ol>
 */
public final class Naming {

    private Naming() {
    }

    /** 动作 → 事务类型 */
    public static String fpTypeOf(String action) {
        if (action == null) {
            return FpaCalculator.EI;
        }
        return switch (action) {
            case "CREATE", "UPDATE", "DELETE", "APPROVE", "IMPORT", "SUBMIT", "CANCEL" -> FpaCalculator.EI;
            case "QUERY", "VIEW", "LIST" -> FpaCalculator.EQ;
            case "EXPORT", "STAT", "REPORT", "PRINT" -> FpaCalculator.EO;
            default -> FpaCalculator.EI;
        };
    }

    public static String kindOf(String action) {
        String fp = fpTypeOf(action);
        if (FpaCalculator.EQ.equals(fp)) {
            return "QUERY";
        }
        if (FpaCalculator.EO.equals(fp)) {
            return "REPORT";
        }
        return "COMMAND";
    }

    public static String httpMethodOf(String action) {
        return switch (action) {
            case "CREATE", "SUBMIT", "APPROVE", "IMPORT" -> "POST";
            case "UPDATE", "CANCEL" -> "PUT";
            case "DELETE" -> "DELETE";
            default -> "GET";
        };
    }

    /** 中文业务词 → 英文，用于表名/类名，未命中时退回 t_agg{n} */
    private static final Map<String, String> PINYIN = new LinkedHashMap<>();

    static {
        String[][] dict = {
                {"捐赠人", "donor"}, {"捐赠", "donation"}, {"受助对象", "recipient"}, {"受助", "recipient"},
                {"物资", "material"}, {"库存", "stock"}, {"发放", "issue"}, {"领取", "claim"},
                {"档案", "profile"}, {"信息", "info"}, {"明细", "item"}, {"记录", "record"},
                {"订单", "order"}, {"商品", "product"}, {"用户", "user"}, {"会员", "member"},
                {"审核", "audit"}, {"审批", "approval"}, {"支付", "payment"}, {"退款", "refund"},
                {"合同", "contract"}, {"项目", "project"}, {"任务", "task"}, {"日志", "log"},
                {"字典", "dict"}, {"分类", "category"}, {"组织", "org"}, {"部门", "dept"},
                {"员工", "staff"}, {"学生", "student"}, {"课程", "course"}, {"成绩", "score"},
                {"预约", "booking"}, {"排班", "schedule"}, {"公告", "notice"}, {"文章", "article"},
                {"评论", "comment"}, {"附件", "attachment"}, {"消息", "message"}, {"凭证", "voucher"},
                {"发票", "invoice"}, {"账户", "account"}, {"资金", "fund"}, {"预算", "budget"},
                {"报表", "report"}, {"统计", "stat"}, {"证书", "certificate"}, {"仓库", "warehouse"},
                {"批次", "batch"}, {"供应商", "supplier"}, {"客户", "customer"}, {"地址", "address"},
                {"医院", "hospital"}, {"医生", "doctor"}, {"病人", "patient"}, {"药品", "drug"},
                {"设备", "device"}, {"工单", "ticket"}, {"车辆", "vehicle"}, {"路线", "route"},
                {"单", "order"}, {"表", "table"}, {"库", "store"}, {"台账", "ledger"},
                {"计划", "plan"}, {"申请", "apply"}, {"审批单", "approval"}, {"结算", "settlement"},
                {"预警", "warning"}, {"阈值", "threshold"}, {"缺口", "gap"}, {"月报", "monthly"},
                {"签收", "signoff"}, {"退回", "return"}, {"效期", "expiry"}, {"类别", "type"}
        };
        for (String[] kv : dict) {
            PINYIN.put(kv[0], kv[1]);
        }
    }

    private static final HanyuPinyinOutputFormat PY_FORMAT = new HanyuPinyinOutputFormat();

    static {
        PY_FORMAT.setCaseType(HanyuPinyinCaseType.LOWERCASE);
        PY_FORMAT.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
        PY_FORMAT.setVCharType(HanyuPinyinVCharType.WITH_V);
    }

    /**
     * 中文名 → 英文片段。
     * 策略：业务词典优先（donation / donor 这类比拼音可读），未收录的走拼音，最后去重。
     * 例：捐赠单号 → donation_order_no；联系方式 → lian_xi_fang_shi
     */
    /** 单字后缀词典：中文单字命中率极低，但业务后缀（单/表/号）必须识别，否则会拼出 dan/hao */
    private static final Map<String, String> SINGLE = Map.ofEntries(
            Map.entry("单", "order"), Map.entry("表", "table"), Map.entry("库", "store"),
            Map.entry("卡", "card"), Map.entry("费", "fee"), Map.entry("率", "rate"),
            Map.entry("码", "code"), Map.entry("号", "no"), Map.entry("价", "price"),
            Map.entry("量", "qty"), Map.entry("人", "person"), Map.entry("日", "date"));

    public static String toEnglish(String cn) {
        if (cn == null || cn.isBlank()) {
            return "";
        }
        List<String> tokens = new ArrayList<>();
        int i = 0;
        while (i < cn.length()) {
            char ch = cn.charAt(i);
            if (!Character.isLetterOrDigit(ch)) {
                i++;
                continue;
            }
            // 英数原样保留
            if (ch < 128) {
                int j = i;
                StringBuilder ascii = new StringBuilder();
                while (j < cn.length() && cn.charAt(j) < 128 && Character.isLetterOrDigit(cn.charAt(j))) {
                    ascii.append(Character.toLowerCase(cn.charAt(j)));
                    j++;
                }
                tokens.add(ascii.toString());
                i = j;
                continue;
            }
            // 词典最长匹配（多字优先，单字兜底）
            boolean hit = false;
            for (int len = Math.min(4, cn.length() - i); len >= 1; len--) {
                if (len == 1) {
                    String one = SINGLE.get(cn.substring(i, i + 1));
                    if (one != null) {
                        tokens.add(one);
                        i++;
                        hit = true;
                    }
                    break;
                }
                String en = PINYIN.get(cn.substring(i, i + len));
                if (en != null) {
                    tokens.add(en);
                    i += len;
                    hit = true;
                    break;
                }
            }
            if (hit) {
                continue;
            }
            // 拼音兜底
            try {
                String[] py = PinyinHelper.toHanyuPinyinStringArray(ch, PY_FORMAT);
                if (py != null && py.length > 0) {
                    tokens.add(py[0]);
                }
            } catch (Exception ignored) {
                // 无法转换的字符直接跳过
            }
            i++;
        }
        // 去重（保留首次出现），避免 donation_donation
        List<String> uniq = new ArrayList<>(new LinkedHashSet<>(tokens));
        return String.join("_", uniq);
    }

    /** 表名：优先人工指定，其次英文推导，最后兜底 */
    public static String tableName(String cnName, String override, int seq) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        String en = toEnglish(cnName);
        if (en.isBlank()) {
            return "t_agg" + (seq + 1);
        }
        return "t_" + en.replaceAll("_+", "_");
    }

    /** 类名 PascalCase */
    public static String className(String cnName, String override, int seq) {
        String base = (override != null && !override.isBlank()) ? override : toEnglish(cnName);
        if (base.isBlank()) {
            return "Agg" + (seq + 1);
        }
        String[] parts = base.split("[_\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isBlank()) {
                continue;
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    /** 接口路径片段 */
    public static String pathSegment(String cnName, int seq) {
        String en = toEnglish(cnName);
        if (en.isBlank()) {
            return "agg" + (seq + 1);
        }
        return en.replaceAll("_+", "-");
    }

    /** 是否为技术字段（不计 DET） */
    public static boolean isTechnicalField(String name) {
        String n = name.toLowerCase();
        return n.matches("(id|created_at|updated_at|create_time|update_time|create_by|update_by|deleted|version|tenant_id|sort|remark_tech)");
    }

    /** 需求文本里出现的动作，用于枚举用例 */
    public static Map<String, String> detectActions(String text) {
        Map<String, String> hits = new LinkedHashMap<>();
        if (text == null) {
            return hits;
        }
        String[][] map = {
                {"新增", "CREATE"}, {"添加", "CREATE"}, {"登记", "CREATE"}, {"录入", "CREATE"}, {"提交", "CREATE"},
                {"修改", "UPDATE"}, {"编辑", "UPDATE"}, {"变更", "UPDATE"},
                {"删除", "DELETE"}, {"作废", "DELETE"},
                {"审核", "APPROVE"}, {"审批", "APPROVE"}, {"复核", "APPROVE"},
                {"查询", "QUERY"}, {"查看", "QUERY"}, {"检索", "QUERY"}, {"列表", "QUERY"},
                {"导出", "EXPORT"}, {"统计", "STAT"}, {"汇总", "STAT"}, {"报表", "STAT"}, {"打印", "PRINT"},
                {"导入", "IMPORT"}
        };
        for (String[] kv : map) {
            if (text.contains(kv[0]) && !hits.containsKey(kv[1])) {
                hits.put(kv[1], kv[0]);
            }
        }
        return hits;
    }
}