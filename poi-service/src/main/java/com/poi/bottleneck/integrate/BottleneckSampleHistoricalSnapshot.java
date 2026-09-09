package com.poi.bottleneck.integrate;

import java.util.Arrays;
import java.util.List;

/**
 * 填写模板示例数据：摘自历史集成/公式验算用例（{@code 12.8T XPO 8DR8…} + {@code 100-002x} 料号族），
 * 仅保留<strong>一个机种</strong>、少量料号，供用户对照格式后自行增删行。
 */
final class BottleneckSampleHistoricalSnapshot {

    static final String MODEL = "12.8T XPO 8DR8 TRO, Sipho, Ara T, 666";
    static final String PROJECT = "500631-2";
    static final String BOM_MODEL = "504-" + MODEL;

    static final String[] PLAN_WEEK_HDRS = {
            "12/1~12/7", "12/8~12/14", "12/15~12/21", "12/22~12/31",
            "1/1~1/7", "1/8~1/14", "1/15~1/21", "1/22~1/31",
            "Oct-26", "Nov-26", "Dec-26"
    };

    static final String[] ARRIVE_WEEK_HDRS = {
            "12/1~12/7", "12/8~12/14", "12/15~12/21", "12/22~12/31",
            "Oct-26", "Nov-26", "Dec-26"
    };

    static final String[] FACTORIES = {"1000", "2000", "5000"};

    private BottleneckSampleHistoricalSnapshot() {
    }

    static List<PlanRow> planRows() {
        return Arrays.asList(
                new PlanRow("PCBA", "1000", new double[]{120, 125, 130, 128, 132, 135, 140, 138, 500, 520, 540}),
                new PlanRow("COC", "2000", new double[]{80, 82, 85, 88, 90, 92, 95, 98, 320, 330, 340}),
                new PlanRow("Module", "5000", new double[]{60, 62, 65, 68, 70, 72, 75, 78, 240, 250, 260})
        );
    }

    /** 9 行 BOM：每制程 3 料，含一组 AlternateGroup 替代关系 */
    static List<BomRow> bomRows() {
        return Arrays.asList(
                new BomRow(BOM_MODEL, "655-0402-TOP", "100-0021", "504-2699", "ALT-655-A", "1",
                        PROJECT, "cap 0402 0.1uF", 2, "MURATA", 0.005, "A"),
                new BomRow(BOM_MODEL, "655-0402-TOP", "100-0024", "504-2699", "ALT-655-A", "2",
                        PROJECT, "cap 0402 1uF", 1, "SAMSUNG", 0.008, "A"),
                new BomRow(BOM_MODEL, "655-0603-TOP", "100-0031", "504-2699", "", "1",
                        PROJECT, "res 0603 10K", 4, "YAGEO", 0.003, "B"),
                new BomRow(BOM_MODEL, "655-COC-TOP", "100-0042", "COC", "", "1",
                        PROJECT, "optical lens assy", 1, "LENS-MFR", 0.01, "A"),
                new BomRow(BOM_MODEL, "655-COC-TOP", "100-0055", "COC", "ALT-655-C", "1",
                        PROJECT, "fiber array", 2, "FOIT", 0.012, "A"),
                new BomRow(BOM_MODEL, "655-COC-TOP", "100-0068", "COC", "ALT-655-C", "2",
                        PROJECT, "fiber array alt", 2, "FOIT-B", 0.012, "A"),
                new BomRow(BOM_MODEL, "655-MOD-TOP", "100-0077", "Module", "", "1",
                        PROJECT, "module housing", 1, "HOUSING-MFR", 0.015, "A"),
                new BomRow(BOM_MODEL, "655-MOD-TOP", "100-0088", "Module", "", "1",
                        PROJECT, "heatsink", 1, "THERMAL-MFR", 0.006, "A"),
                new BomRow(BOM_MODEL, "655-MOD-TOP", "100-0099", "Module", "", "1",
                        PROJECT, "label kit", 1, "LABEL-MFR", 0.002, "A")
        );
    }

    static List<MatRow> matRows() {
        return Arrays.asList(
                new MatRow("100-0021", "A", "cap 0402 0.1uF", "P1", "MURATA", 14, "被动-电容", 0.005),
                new MatRow("100-0024", "A", "cap 0402 1uF", "P1", "SAMSUNG", 21, "被动-电容", 0.008),
                new MatRow("100-0031", "B", "res 0603 10K", "P2", "YAGEO", 14, "被动-电阻", 0.003),
                new MatRow("100-0042", "A", "optical lens assy", "P3", "LENS-MFR", 28, "光学件", 0.01),
                new MatRow("100-0055", "A", "fiber array", "P3", "FOIT", 35, "光学件", 0.012),
                new MatRow("100-0068", "A", "fiber array alt", "P3", "FOIT-B", 35, "光学件", 0.012),
                new MatRow("100-0077", "A", "module housing", "P4", "HOUSING-MFR", 42, "结构件", 0.015),
                new MatRow("100-0088", "A", "heatsink", "P4", "THERMAL-MFR", 21, "结构件", 0.006),
                new MatRow("100-0099", "A", "label kit", "P5", "LABEL-MFR", 7, "包材", 0.002)
        );
    }

    static List<StockRow> stockRows() {
        return Arrays.asList(
                new StockRow("1000", "100-0021", 850, 120, "LS-1000", 45),
                new StockRow("2000", "100-0021", 420, 80, "LS-2000", 30),
                new StockRow("5000", "100-0021", 210, 40, "LS-5000", 15),
                new StockRow("1000", "100-0024", 620, 95, "LS-1000", 38),
                new StockRow("2000", "100-0024", 310, 55, "LS-2000", 22),
                new StockRow("5000", "100-0024", 180, 30, "LS-5000", 12),
                new StockRow("1000", "100-0031", 1200, 200, "LS-1000", 60),
                new StockRow("2000", "100-0031", 600, 100, "LS-2000", 40),
                new StockRow("5000", "100-0031", 300, 50, "LS-5000", 20),
                new StockRow("1000", "100-0042", 95, 15, "LS-1000", 8),
                new StockRow("2000", "100-0042", 48, 8, "LS-2000", 5),
                new StockRow("5000", "100-0042", 24, 4, "LS-5000", 3),
                new StockRow("1000", "100-0055", 72, 12, "LS-1000", 6),
                new StockRow("2000", "100-0055", 36, 6, "LS-2000", 4),
                new StockRow("5000", "100-0055", 18, 3, "LS-5000", 2),
                new StockRow("1000", "100-0068", 55, 9, "LS-1000", 5),
                new StockRow("2000", "100-0068", 28, 5, "LS-2000", 3),
                new StockRow("5000", "100-0068", 14, 2, "LS-5000", 1),
                new StockRow("1000", "100-0077", 40, 6, "LS-1000", 4),
                new StockRow("2000", "100-0077", 20, 3, "LS-2000", 2),
                new StockRow("5000", "100-0077", 10, 2, "LS-5000", 1),
                new StockRow("1000", "100-0088", 88, 14, "LS-1000", 7),
                new StockRow("2000", "100-0088", 44, 7, "LS-2000", 4),
                new StockRow("5000", "100-0088", 22, 4, "LS-5000", 2),
                new StockRow("1000", "100-0099", 500, 80, "LS-1000", 25),
                new StockRow("2000", "100-0099", 250, 40, "LS-2000", 15),
                new StockRow("5000", "100-0099", 125, 20, "LS-5000", 8)
        );
    }

    static List<RdRow> rdRows() {
        return Arrays.asList(
                new RdRow("100-0021", PROJECT, MODEL),
                new RdRow("100-0024", PROJECT, MODEL),
                new RdRow("100-0031", PROJECT, MODEL),
                new RdRow("100-0042", "RD-OTHER-1", MODEL),
                new RdRow("100-0055", PROJECT, MODEL),
                new RdRow("100-0068", PROJECT, MODEL),
                new RdRow("100-0077", PROJECT, MODEL),
                new RdRow("100-0088", PROJECT, MODEL),
                new RdRow("100-0099", PROJECT, MODEL)
        );
    }

    static List<ArriveRow> arriveRows() {
        return Arrays.asList(
                new ArriveRow("100-0021", new double[]{200, 180, 160, 150, 480, 500, 520}),
                new ArriveRow("100-0024", new double[]{150, 140, 130, 120, 360, 380, 400}),
                new ArriveRow("100-0031", new double[]{400, 380, 360, 340, 960, 1000, 1040}),
                new ArriveRow("100-0042", new double[]{30, 28, 26, 24, 72, 75, 78}),
                new ArriveRow("100-0055", new double[]{24, 22, 20, 18, 56, 58, 60}),
                new ArriveRow("100-0068", new double[]{18, 16, 14, 12, 42, 44, 46}),
                new ArriveRow("100-0077", new double[]{12, 11, 10, 9, 28, 30, 32}),
                new ArriveRow("100-0088", new double[]{20, 18, 16, 14, 52, 54, 56}),
                new ArriveRow("100-0099", new double[]{100, 95, 90, 85, 240, 250, 260})
        );
    }

    static List<AltGroupRow> altGroupRows() {
        return Arrays.asList(
                new AltGroupRow(MODEL, "100-0021", "ALT-655-A"),
                new AltGroupRow(MODEL, "100-0024", "ALT-655-A"),
                new AltGroupRow(MODEL, "100-0055", "ALT-655-C"),
                new AltGroupRow(MODEL, "100-0068", "ALT-655-C")
        );
    }

    static final class PlanRow {
        final String proc;
        final String factory;
        final double[] weeks;

        PlanRow(String proc, String factory, double[] weeks) {
            this.proc = proc;
            this.factory = factory;
            this.weeks = weeks;
        }
    }

    static final class BomRow {
        final String model;
        final String parentPn;
        final String pn;
        final String proc;
        final String altGroup;
        final String priority;
        final String project;
        final String desc;
        final double qty;
        final String supp;
        final double scrap;
        final String ver;

        BomRow(String model, String parentPn, String pn, String proc, String altGroup, String priority,
               String project, String desc, double qty, String supp, double scrap, String ver) {
            this.model = model;
            this.parentPn = parentPn;
            this.pn = pn;
            this.proc = proc;
            this.altGroup = altGroup;
            this.priority = priority;
            this.project = project;
            this.desc = desc;
            this.qty = qty;
            this.supp = supp;
            this.scrap = scrap;
            this.ver = ver;
        }
    }

    static final class MatRow {
        final String pn;
        final String ver;
        final String desc;
        final String buy;
        final String mfr;
        final int lt;
        final String category;
        final double assemblyScrap;

        MatRow(String pn, String ver, String desc, String buy, String mfr, int lt, String category,
               double assemblyScrap) {
            this.pn = pn;
            this.ver = ver;
            this.desc = desc;
            this.buy = buy;
            this.mfr = mfr;
            this.lt = lt;
            this.category = category;
            this.assemblyScrap = assemblyScrap;
        }
    }

    static final class StockRow {
        final String factory;
        final String pn;
        final double stockSum;
        final double rdOpr;
        final String lineSide;
        final double opoSum;

        StockRow(String factory, String pn, double stockSum, double rdOpr, String lineSide, double opoSum) {
            this.factory = factory;
            this.pn = pn;
            this.stockSum = stockSum;
            this.rdOpr = rdOpr;
            this.lineSide = lineSide;
            this.opoSum = opoSum;
        }
    }

    static final class RdRow {
        final String pn;
        final String project;
        final String model;

        RdRow(String pn, String project, String model) {
            this.pn = pn;
            this.project = project;
            this.model = model;
        }
    }

    static final class ArriveRow {
        final String pn;
        final double[] weeks;

        ArriveRow(String pn, double[] weeks) {
            this.pn = pn;
            this.weeks = weeks;
        }
    }

    static final class AltGroupRow {
        final String model;
        final String pn;
        final String altGroup;

        AltGroupRow(String model, String pn, String altGroup) {
            this.model = model;
            this.pn = pn;
            this.altGroup = altGroup;
        }
    }
}
