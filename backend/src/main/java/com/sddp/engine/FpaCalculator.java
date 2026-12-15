package com.sddp.engine;

import java.util.Map;

/**
 * IFPUG 功能点复杂度与权重计算。纯函数、无状态，全部口径固定在此，避免"我觉得这个挺复杂"。
 *
 * <p>矩阵（行=DET 档位，列=RET 或 FTR 档位）：
 * <pre>
 * ILF/EIF : DET 1-19 / 20-50 / >50   ×  RET 1 / 2-5 / >=6
 * EI      : DET 1-4  / 5-15  / >15   ×  FTR 0-1 / 2 / >=3
 * EO/EQ   : DET 1-5  / 6-19  / >19   ×  FTR 0-1 / 2-3 / >=4
 * 低/中/高 3x3 -> 取 [L,L,H],[L,M,H],[L,H,H]
 * </pre>
 */
public final class FpaCalculator {

    public static final String ILF = "ILF";
    public static final String EIF = "EIF";
    public static final String EI = "EI";
    public static final String EO = "EO";
    public static final String EQ = "EQ";

    /** 权重表 [低, 中, 高] */
    private static final Map<String, int[]> WEIGHTS = Map.of(
            EI, new int[]{3, 4, 6},
            EO, new int[]{4, 5, 7},
            EQ, new int[]{3, 4, 6},
            ILF, new int[]{7, 10, 15},
            EIF, new int[]{5, 7, 10}
    );

    public static final String[] COMPLEXITY = {"低", "中", "高"};

    private static final int[][] MATRIX = {{0, 0, 1}, {0, 1, 2}, {1, 2, 2}};

    private FpaCalculator() {
    }

    public static boolean isDataFunction(String fpType) {
        return ILF.equals(fpType) || EIF.equals(fpType);
    }

    /** 由 DET 与 RET/FTR 计算复杂度档位 0/1/2 */
    public static int complexityIndex(String fpType, int det, int x) {
        int dB;
        int xB;
        switch (fpType) {
            case ILF, EIF -> {
                dB = det <= 19 ? 0 : (det <= 50 ? 1 : 2);
                xB = x <= 1 ? 0 : (x <= 5 ? 1 : 2);
            }
            case EI -> {
                dB = det <= 4 ? 0 : (det <= 15 ? 1 : 2);
                xB = x <= 1 ? 0 : (x == 2 ? 1 : 2);
            }
            default -> { // EO / EQ
                dB = det <= 5 ? 0 : (det <= 19 ? 1 : 2);
                xB = x <= 1 ? 0 : (x <= 3 ? 1 : 2);
            }
        }
        return MATRIX[dB][xB];
    }

    public static int weight(String fpType, int complexityIdx) {
        return WEIGHTS.getOrDefault(fpType, new int[]{0, 0, 0})[complexityIdx];
    }

    public static String complexityName(int idx) {
        return COMPLEXITY[Math.max(0, Math.min(2, idx))];
    }

    /** 复杂度 + 权重一次算出 */
    public static Result evaluate(String fpType, int det, int ret, int ftr) {
        int x = isDataFunction(fpType) ? Math.max(ret, 1) : Math.max(ftr, 0);
        int idx = complexityIndex(fpType, det, x);
        return new Result(complexityName(idx), weight(fpType, idx));
    }

    /**
     * VAF = 0.65 + 0.01 × TDI，合法区间 0.65~1.35。
     *
     * <p>TDI = 0 视为「尚未评估系统特征」，此时不做调整（VAF = 1.0）。
     * 直接用公式会得到 0.65，等于凭空打七折——这是把估算做错的经典方式。
     */
    public static double vaf(int tdi) {
        if (tdi <= 0) {
            return 1.0;
        }
        double v = 0.65 + 0.01 * tdi;
        return Math.round(v * 100) / 100.0;
    }

    public record Result(String complexity, int weight) {
    }
}