package com.pva.materialplan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 「光学投产汇总」整包导出，版式严格对齐 {@code RD物料总需求--2026.xlsx}。
 *
 * <p>每张 Sheet 的取数口径：</p>
 * <table>
 *   <tr><th>Sheet</th><th>来源</th></tr>
 *   <tr><td>光学投产汇总</td><td>BN_DemandMaintain；每组三行（销售预测 / 光学投产-DP / 瓶颈分配-物料）</td></tr>
 *   <tr><td>PCBA投产汇总</td><td>BOM维护 PCBA/EVB 行；PM/MC 由机种带出项目清单；每组三行去掉销售预测</td></tr>
 *   <tr><td>库存</td><td>PVA_RdInventory 按料号汇总</td></tr>
 *   <tr><td>PIC需求</td><td>光学投产汇总里 PIC≠无 的行</td></tr>
 *   <tr><td>BOM清单&amp;需求-DP</td><td>BOM维护 + 大替代组；月用量按公式算</td></tr>
 *   <tr><td>大替代组</td><td>实时计算；无替代组的不填</td></tr>
 *   <tr><td>大制程</td><td>BOM维护制程端去重 + 项目清单</td></tr>
 * </table>
 */
@Service
public class MpDemandFullExportService {

    /** 类型行顺序：每组固定三行。 */
    static final String TYPE_SALES = "销售预测";
    static final String TYPE_OPTICAL_DP = "光学投产-DP";
    static final String TYPE_BOTTLENECK = "瓶颈分配-物料";

    private static final String[] TYPE_ORDER = {TYPE_SALES, TYPE_OPTICAL_DP, TYPE_BOTTLENECK};

    private final JdbcTemplate jdbc;
    private final MpMaintainService maintainService;
    private final AltGroupLargeService altGroupService;

    public MpDemandFullExportService(JdbcTemplate jdbc, MpMaintainService maintainService,
                                     AltGroupLargeService altGroupService) {
        this.jdbc = jdbc;
        this.maintainService = maintainService;
        this.altGroupService = altGroupService;
    }

    public byte[] exportFull(String user, String scope) throws Exception {
        String uid = requireUser(user);
        MpDemandWorkbookBuilder builder = new MpDemandWorkbookBuilder();

        // 一次取齐：光学投产 + 项目清单 + 库存 + 大替代组，各 Sheet 复用
        ExportContext ctx = loadContext(uid, scope);

        writeDemandSheet(builder, ctx);
        writePcbaSheet(builder, ctx);
        writeInventorySheet(builder, ctx);
        writePicSheet(builder, ctx);
        writePivotSheets(builder);
        writeBomDemandSheet(builder, ctx);
        writeAltGroupSheet(builder, ctx);
        writeProcessSheet(builder, ctx);

        return builder.toBytes();
    }

    // ================================================================== 上下文

    /** 各 Sheet 共用的数据。 */
    private static final class ExportContext {
        List<Map<String, Object>> periods = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> demandRows = new ArrayList<Map<String, Object>>();
        /** 机种 → 项目清单行（PM/MC/项目名/项目组）。 */
        Map<String, Map<String, Object>> projectByModel = new LinkedHashMap<String, Map<String, Object>>();
        /** 项目号 → 项目清单行。 */
        Map<String, Map<String, Object>> projectByCode = new LinkedHashMap<String, Map<String, Object>>();
        /** 料号 → 库存汇总。 */
        Map<String, Map<String, Object>> stockByPn = new LinkedHashMap<String, Map<String, Object>>();
        /** 料号 → 大替代组/优先级。 */
        Map<String, Map<String, Object>> altByPn = new LinkedHashMap<String, Map<String, Object>>();
        List<Map<String, Object>> bomRows = new ArrayList<Map<String, Object>>();
        String versionNo = "";
        String snapshotDate = "";
    }

    private ExportContext loadContext(String uid, String scope) {
        ExportContext ctx = new ExportContext();
        Map<String, Object> demand = maintainService.loadDemand(uid, scope, null);
        ctx.periods = listOf(demand.get("periods"));
        ctx.demandRows = listOf(demand.get("rows"));
        ctx.versionNo = str(demand.get("versionNo"));

        ctx.projectByCode = loadProjectByCode();
        ctx.projectByModel = loadProjectByModel(ctx.projectByCode);
        ctx.stockByPn = loadStockByPn(ctx);
        ctx.altByPn = loadAltByPn();
        ctx.bomRows = loadBomRows();
        return ctx;
    }

    // ================================================================== 1. 光学投产汇总

    /**
     * 光学投产汇总：A~H 固定 + I~U 月汇总 + V~Z 空 + AA/AB 标记 + AC/AD Total + AE 分隔 + AF 起周区间。
     * <p>每组（机种+项目号）固定三行：销售预测 / 光学投产-DP / 瓶颈分配-物料。</p>
     */
    private void writeDemandSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        List<Integer> groupSizes = new ArrayList<Integer>();
        for (List<Map<String, Object>> group : groupDemandRows(ctx.demandRows)) {
            int before = rows.size();
            for (String type : TYPE_ORDER) {
                Map<String, Object> src = findRowOfType(group, type);
                if (src == null && TYPE_SALES.equals(type)) {
                    // 销售预测行缺失时用组内首行占位（保持每组三行）
                    src = group.isEmpty() ? null : group.get(0);
                    if (src != null) {
                        rows.add(buildDemandRow(src, ctx, TYPE_SALES, true));
                        continue;
                    }
                }
                if (src == null) {
                    continue;
                }
                rows.add(buildDemandRow(src, ctx, type, false));
            }
            if (rows.size() > before) {
                groupSizes.add(Integer.valueOf(rows.size() - before));
            }
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.DEMAND, demandHeaders(ctx),
                rows, groupSizes, demandNotes(ctx));
    }

    /** 表头：A~H + I~U 月 + V~Z 空 + AA/AB + AC/AD + AE + AF.. 周。 */
    private String[][] demandHeaders(ExportContext ctx) {
        List<String[]> h = new ArrayList<String[]>();
        for (String[] f : MpDemandExportSheets.DEMAND_FIXED) {
            h.add(f);
        }
        List<String> monthLabels = monthLabels(ctx.periods);
        for (int i = 0; i < MpDemandExportSheets.DEMAND_MONTH_COLS; i++) {
            String label = i < monthLabels.size() ? monthLabels.get(i) : "NA";
            h.add(new String[]{"month" + i, label});
        }
        for (int i = 0; i < 5; i++) {
            h.add(new String[]{"na" + i, "NA"});
        }
        h.add(new String[]{"hasBom", "是否有BOM"});
        h.add(new String[]{"isJit", "是否-JIT"});
        h.add(new String[]{"total26", "Total-26"});
        h.add(new String[]{"total27", "Total-27"});
        h.add(new String[]{"manual", "手动填写>>"});
        for (int i = 0; i < ctx.periods.size(); i++) {
            h.add(new String[]{"week" + i, str(ctx.periods.get(i).get("label"))});
        }
        return h.toArray(new String[0][]);
    }

    /** 第 1~3 行说明。 */
    private List<String[]> demandNotes(ExportContext ctx) {
        List<String[]> notes = new ArrayList<String[]>();
        List<String> r1 = new ArrayList<String>();
        List<String> r2 = new ArrayList<String>();
        List<String> r3 = new ArrayList<String>();
        List<String> monthLabels = monthLabels(ctx.periods);
        // 第 3 行写「光学投产-WK 不考虑假期」+ 周区间
        r3.add("表格添加列，需求里要改列数");
        int weekStart = 8 + MpDemandExportSheets.DEMAND_MONTH_COLS + 5 + 2 + 2 + 1;
        while (r3.size() < weekStart) {
            r3.add("");
        }
        r3.add("光学投产-WK 不考虑假期");
        for (Map<String, Object> p : ctx.periods) {
            r3.add(str(p.get("label")));
        }
        notes.add(r1.toArray(new String[0]));
        notes.add(r2.toArray(new String[0]));
        notes.add(r3.toArray(new String[0]));
        return notes;
    }

    /** 单行：A=机种&类型，I~U=月汇总，AC/AD=Total，AF..=周值。 */
    private String[] buildDemandRow(Map<String, Object> src, ExportContext ctx,
                                    String type, boolean forceZero) {
        List<String> out = new ArrayList<String>();
        String model = str(src.get("modelName"));
        String projectCode = str(src.get("projectCode"));
        Map<String, Object> proj = projectOf(ctx, model, projectCode);

        out.add(model + type);                                        // A 辅助列 = B&H
        out.add(model);                                               // B 机种
        out.add(projectCode);                                         // C 项目号
        out.add(proj == null ? str(src.get("pm")) : str(proj.get("Pm")));        // D PM
        out.add(proj == null ? str(src.get("mc")) : str(proj.get("Mc")));        // E MC
        out.add(str(src.get("factory")));                             // F 工厂
        out.add(str(src.get("pic")));                                 // G PIC
        out.add(type);                                                // H 类型

        // I~U：月汇总（把该月下的周值求和）
        List<BigDecimal> monthSums = monthSums(src, ctx.periods);
        for (int i = 0; i < MpDemandExportSheets.DEMAND_MONTH_COLS; i++) {
            BigDecimal v = i < monthSums.size() ? monthSums.get(i) : BigDecimal.ZERO;
            out.add(forceZero ? "0" : numStr(v));
        }
        // V~Z：NA
        for (int i = 0; i < 5; i++) {
            out.add("NA");
        }
        // AA 是否有BOM
        out.add(hasBomOf(ctx, model) ? "有" : "无");
        // AB 是否-JIT
        out.add("否");
        // AC Total-26 / AD Total-27
        out.add(numStr(sum(monthSums, 0, 12)));
        out.add(numStr(sum(monthSums, 12, monthSums.size())));
        // AE 手动填写>>
        out.add("手动填写>>");
        // AF.. 周值
        List<?> qty = src.get("qty") instanceof List ? (List<?>) src.get("qty") : null;
        for (int i = 0; i < ctx.periods.size(); i++) {
            Object v = qty != null && i < qty.size() ? qty.get(i) : null;
            out.add(forceZero ? "0" : numStr(dec(v)));
        }
        return out.toArray(new String[0]);
    }

    // ================================================================== 2. PCBA投产汇总

    /**
     * PCBA投产汇总：按 BOM 里 504- 开头或类型=PCBA 的行。
     * <p>PM/MC 由「机种」从项目清单带出；每组三行 = 光学投产去掉销售预测后剩的三行。</p>
     */
    private void writePcbaSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        List<Integer> groupSizes = new ArrayList<Integer>();
        for (List<Map<String, Object>> group : groupDemandRows(ctx.demandRows)) {
            Map<String, Object> head = group.isEmpty() ? null : group.get(0);
            if (head == null) {
                continue;
            }
            String model = str(head.get("modelName"));
            Map<String, Object> proj = projectOf(ctx, model, str(head.get("projectCode")));
            List<Map<String, Object>> pcbas = pcbaBomOf(ctx, model);
            if (pcbas.isEmpty()) {
                continue;
            }
            // 每组三行：光学投产-DP / 瓶颈分配-物料 / 备料（去掉销售预测）
            List<String> types = new ArrayList<String>();
            for (Map<String, Object> r : group) {
                String t = str(r.get("materialType"));
                if (!TYPE_SALES.equals(t) && !t.isEmpty() && !types.contains(t)) {
                    types.add(t);
                }
            }
            if (types.isEmpty()) {
                types.add(TYPE_OPTICAL_DP);
            }
            for (String type : types) {
                Map<String, Object> src = findRowOfType(group, type);
                if (src == null) {
                    src = head;
                }
                for (Map<String, Object> bom : pcbas) {
                    rows.add(buildPcbaRow(src, bom, proj, type, ctx));
                }
                groupSizes.add(Integer.valueOf(pcbas.size()));
            }
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.PCBA, MpDemandExportSheets.PCBA_FIXED,
                rows, groupSizes, null);
    }

    /** 单行 PCBA。 */
    private String[] buildPcbaRow(Map<String, Object> src, Map<String, Object> bom,
                                  Map<String, Object> proj, String type, ExportContext ctx) {
        String model = str(src.get("modelName"));
        String projectCode = proj == null ? str(src.get("projectCode")) : str(proj.get("ProjectCode"));
        String pcbaNo = str(bom.get("ProcessOrPcba"));
        String pcbaVer = str(bom.get("PcbaEvbVer"));
        Map<String, Object> stock = stockOf(ctx, pcbaNo);
        // PCB 料号：优先取 BOM 里 280- 开头的 ParentPn/TopPn；504- 是 PCBA 本身不是 PCB
        String pcbNo = pcbNoOf(bom);
        Map<String, Object> pcbStock = stockOf(ctx, pcbNo);

        return new String[]{
                model + type,                                   // B 校验-光学投产
                pcbaNo + pcbaVer + model + type,                // C 辅助列 BOM清单校验
                model,                                          // D 机种
                projectCode,                                    // E 项目号
                proj == null ? "" : str(proj.get("Pm")),        // F PM ← 项目清单
                proj == null ? "" : str(proj.get("Mc")),        // G MC ← 项目清单
                str(src.get("factory")),                        // H 工厂
                "否",                                            // I 是否存在DO工单
                "正常",                                          // J SMT类型
                pcbaNo,                                         // K PCBA/EVB料号
                pcbaVer,                                        // L PCBA/EVB版本
                str(bom.get("QtyBom")),                         // M PCBA用量
                pcbNo,                                          // N PCB料号
                stockNum(stock, "mfgStock"),                    // O
                sumStock(stock, "mfgPrpo", "mfgPo"),            // P
                stockNum(stock, "rdStock"),                     // Q
                sumStock(stock, "rdPrpo", "rdPo"),              // R
                stockNum(pcbStock, "rdStock"),                  // S
                sumStock(pcbStock, "rdPrpo", "rdPo"),           // T
                type                                            // U 类型
        };
    }

    // ================================================================== 3. 库存

    /**
     * 库存：按料号汇总（SUM），不是逐行仓库明细。
     * <p>参考文件列：料号 | MFG-库存 | MFG-审核中的PRPO | MFG-执行中的PO |
     * RD-总库存多厂区 | RD-审核中的PRPO | RD-执行中的PO | PR-Icord审批中 | 日期。</p>
     */
    private void writeInventorySheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        for (Map.Entry<String, Map<String, Object>> e : ctx.stockByPn.entrySet()) {
            Map<String, Object> s = e.getValue();
            rows.add(new String[]{
                    e.getKey(),                                     // B 料号
                    numStr(dec(s.get("mfgStock"))),                 // C
                    numStr(dec(s.get("mfgPrpo"))),                  // D
                    numStr(dec(s.get("mfgPo"))),                    // E
                    numStr(dec(s.get("rdStock"))),                  // F
                    numStr(dec(s.get("rdPrpo"))),                   // G
                    numStr(dec(s.get("rdPo"))),                     // H
                    numStr(dec(s.get("prIcord"))),                  // I
                    ctx.snapshotDate                                // J
            });
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.INVENTORY,
                MpDemandExportSheets.INVENTORY_FIXED, rows, null, null);
    }

    // ================================================================== 4. PIC需求

    /**
     * PIC需求：只取光学投产里 PIC 不是「无」的行。
     * <p>PIC 用量 / PIC 料号 暂无主数据，先留空。</p>
     */
    private void writePicSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        Set<String> seen = new LinkedHashSet<String>();
        for (List<Map<String, Object>> group : groupDemandRows(ctx.demandRows)) {
            for (Map<String, Object> src : group) {
                String pic = str(src.get("pic"));
                if (pic.isEmpty() || "无".equals(pic) || "NA".equalsIgnoreCase(pic)) {
                    continue;
                }
                String type = str(src.get("materialType"));
                if (TYPE_SALES.equals(type)) {
                    continue;
                }
                String model = str(src.get("modelName"));
                String projectCode = str(src.get("projectCode"));
                if (!seen.add(model + "\t" + projectCode + "\t" + type)) {
                    continue;
                }
                Map<String, Object> proj = projectOf(ctx, model, projectCode);
                // PIC 料号/PIC 用量：BOM 里同机种的 PIC 行才有，取第一行
                Map<String, Object> picBom = picBomOf(ctx, model, pic);
                rows.add(new String[]{
                        proj == null ? "" : str(proj.get("ProjectName")),          // B 项目
                        model,                                                     // C 机种
                        projectCode,                                               // D 项目号
                        proj == null ? str(src.get("pm")) : str(proj.get("Pm")),    // E
                        proj == null ? str(src.get("mc")) : str(proj.get("Mc")),    // F
                        pic,                                                       // G PIC
                        str(src.get("factory")),                                   // H 工厂
                        picBom == null ? "1" : str(picBom.get("QtyBom")),           // I PIC 用量
                        picBom == null ? "" : str(picBom.get("BomMaterialNo")),     // J PIC料号
                        picBom == null ? "" : str(picBom.get("ProcessOrPcba")),     // K 制程端
                        ctx.versionNo,                                             // L 版本号
                        type                                                       // M 类型
                });
            }
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.PIC_DEMAND,
                MpDemandExportSheets.PIC_DEMAND_FIXED, rows, null, null);
    }

    // ================================================================== 5. 透视（占位）

    private void writePivotSheets(MpDemandWorkbookBuilder builder) {
        builder.writeHeader4Sheet(MpDemandExportSheets.PIVOT_DP2,
                new String[][]{{"note", "说明"}},
                new ArrayList<String[]>(), null,
                java.util.Arrays.asList(
                        new String[]{"【待接入】透视数据-DP2 为 Excel 数据透视表，导出不还原透视。"},
                        null, null));
        builder.writeHeader4Sheet(MpDemandExportSheets.PIVOT_DP1,
                new String[][]{{"note", "说明"}},
                new ArrayList<String[]>(), null,
                java.util.Arrays.asList(
                        new String[]{"【待接入】透视数据-DP1 为 Excel 数据透视表，导出不还原透视。"},
                        null, null));
    }

    // ================================================================== 6. BOM清单&需求-DP

    /**
     * BOM清单&amp;需求-DP：BOM 每一行的月用量按三条公式算。
     *
     * <pre>
     * 1) 物料类型 = PCBA / EVB：
     *      月用量 = PCBA投产(该月) × Qty-BOM
     * 2) 物料类型 = 原材料 且 制程端 = COC：
     *      月用量 = 光学投产(该月) / 0.9 × Qty-BOM × (1 + 报废率)
     * 3) 物料类型 = 原材料 其他：
     *      月用量 = 光学投产(该月) × Qty-BOM × (1 + 报废率)
     * </pre>
     */
    private void writeBomDemandSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        List<String> monthLabels = monthLabels(ctx.periods);
        // 光学投产（机种+类型）各月合计
        Map<String, List<BigDecimal>> opticalByKey = demandMonthMap(ctx, false);
        // PCBA 投产（料号+版本+机种+类型）各月合计
        Map<String, List<BigDecimal>> pcbaByKey = demandMonthMap(ctx, true);

        for (Map<String, Object> bom : ctx.bomRows) {
            String pn = str(bom.get("BomMaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            Map<String, Object> alt = ctx.altByPn.get(pn);
            Map<String, Object> proj = projectOf(ctx, str(bom.get("ModelName")),
                    str(bom.get("ProjectCode")));
            List<BigDecimal> months = bomMonthValues(bom, opticalByKey, pcbaByKey, ctx);

            List<String> out = new ArrayList<String>();
            out.add(str(bom.get("MaterialType")) + "|" + str(bom.get("ModelName")) + "|" + pn);
            out.add(proj == null ? "" : str(proj.get("ProjectName")));
            out.add(proj == null ? str(bom.get("ProjectGroup")) : str(proj.get("ProductGroup")));
            out.add(str(bom.get("MaterialType")));
            out.add(str(bom.get("ModelName")));
            out.add(str(bom.get("ProjectCode")));
            out.add(str(bom.get("ProcessOrPcba")));
            out.add(str(bom.get("PcbaEvbVer")));
            out.add(str(bom.get("TopPn")));
            out.add(str(bom.get("ParentPn")));
            out.add(pn);
            out.add(str(bom.get("VersionRev")));
            out.add(str(bom.get("OwnerName")));
            out.add(str(bom.get("PartType")));
            out.add(str(bom.get("Description")));
            out.add(str(bom.get("QtyBom")));
            out.add(str(bom.get("ScrapRate")));
            out.add(str(bom.get("Supplier")));
            out.add(str(bom.get("Remark")));
            out.add(str(bom.get("AltGroup")));
            out.add(str(bom.get("Priority")));
            out.add(str(bom.get("MaterialPhase")));
            out.add(alt == null ? "" : str(alt.get("altGroupLargePriority")));
            out.add(alt == null ? "" : str(alt.get("altGroupLarge")));
            out.add(str(bom.get("QtyBom")));                // Z 需求用量
            for (int m = 0; m < MpDemandExportSheets.DEMAND_MONTH_COLS; m++) {
                out.add(numStr(m < months.size() ? months.get(m) : BigDecimal.ZERO));
            }
            out.add(numStr(sum(months, 0, 6)));             // 6个月总需求
            rows.add(out.toArray(new String[0]));
        }

        List<String[]> h = new ArrayList<String[]>();
        for (String[] f : MpDemandExportSheets.BOM_DEMAND_FIXED) {
            h.add(f);
        }
        for (int i = 0; i < MpDemandExportSheets.DEMAND_MONTH_COLS; i++) {
            String label = i < monthLabels.size() ? monthLabels.get(i) : "NA";
            h.add(new String[]{"month" + i, label});
        }
        h.add(new String[]{"sixMonth", "6个月总需求"});
        builder.writeHeader4Sheet(MpDemandExportSheets.BOM_DEMAND,
                h.toArray(new String[0][]), rows, null, null);
    }

    /** BOM 一行的 13 个月用量（三条公式）。 */
    private List<BigDecimal> bomMonthValues(Map<String, Object> bom,
                                            Map<String, List<BigDecimal>> opticalByKey,
                                            Map<String, List<BigDecimal>> pcbaByKey,
                                            ExportContext ctx) {
        String materialType = str(bom.get("MaterialType"));
        String model = str(bom.get("ModelName"));
        String process = str(bom.get("ProcessOrPcba"));
        String ver = str(bom.get("PcbaEvbVer"));
        BigDecimal ab = decOrZero(bom.get("QtyBom"));
        BigDecimal u = decOrZero(bom.get("ScrapRate"));
        BigDecimal onePlusU = BigDecimal.ONE.add(u);

        List<BigDecimal> months = new ArrayList<BigDecimal>();
        for (int m = 0; m < MpDemandExportSheets.DEMAND_MONTH_COLS; m++) {
            BigDecimal val = BigDecimal.ZERO;
            if (isPcbaOrEvb(materialType, process)) {
                // 公式 1：PCBA 投产 × Qty-BOM（投产表口径是「机种 + 类型」）
                List<BigDecimal> pcba = pcbaByKey.get(model + "\t" + TYPE_OPTICAL_DP);
                BigDecimal v = pcba != null && m < pcba.size() ? pcba.get(m) : BigDecimal.ZERO;
                val = v.multiply(ab);
            } else if ("原材料".equals(materialType)) {
                List<BigDecimal> opt = opticalByKey.get(model + "\t" + TYPE_OPTICAL_DP);
                BigDecimal v = opt != null && m < opt.size() ? opt.get(m) : BigDecimal.ZERO;
                if ("COC".equalsIgnoreCase(process)) {
                    val = v.divide(new BigDecimal("0.9"), 10, java.math.RoundingMode.HALF_UP)
                            .multiply(ab).multiply(onePlusU);
                } else {
                    val = v.multiply(ab).multiply(onePlusU);
                }
            }
            months.add(val);
        }
        return months;
    }

    // ================================================================== 7. 大替代组

    /**
     * 大替代组：实时计算。
     * <p><b>没有替代组的料号不输出</b>（参考文件里只有真正互为替代的才填）。</p>
     */
    private void writeAltGroupSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        for (Map<String, Object> alt : ctx.altByPn.values()) {
            String large = str(alt.get("altGroupLarge"));
            String altGroup = str(alt.get("altGroup"));
            if (large.isEmpty() && altGroup.isEmpty()) {
                continue;   // 没有替代组 → 不填
            }
            rows.add(new String[]{
                    str(alt.get("bomMaterialNo")),
                    "",                                          // 品类（待物料主数据）
                    "",                                          // 供应商（待物料主数据）
                    large,
                    str(alt.get("purchaseAdvice")),              // 备注
                    altGroup,                                    // 制程端
                    str(alt.get("altGroupLargePriority")),
                    str(alt.get("inventoryQty")),
                    str(alt.get("qtyOver365")),
                    str(alt.get("qty181To360")),
                    str(alt.get("purchaseAdvice"))
            });
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.ALT_GROUP,
                MpDemandExportSheets.ALT_GROUP_FIXED, rows, null, null);
    }

    // ================================================================== 8. 大制程

    private void writeProcessSheet(MpDemandWorkbookBuilder builder, ExportContext ctx) {
        List<String[]> rows = new ArrayList<String[]>();
        Set<String> seen = new LinkedHashSet<String>();
        for (Map<String, Object> bom : ctx.bomRows) {
            String process = str(bom.get("ProcessOrPcba"));
            if (process.isEmpty() || !seen.add(process)) {
                continue;
            }
            Map<String, Object> proj = ctx.projectByCode.get(str(bom.get("ProjectCode")));
            rows.add(new String[]{
                    process,
                    process,
                    "0",
                    str(bom.get("ProjectCode")),
                    proj == null ? "" : str(proj.get("ProjectName")),
                    proj == null ? "" : str(proj.get("Phase")),
                    proj == null ? "" : str(proj.get("Pm")),
                    proj == null ? "" : str(proj.get("Tl")),
                    proj == null ? "" : str(proj.get("Pdm")),
                    process.startsWith("504-") ? process : "",
                    "",
                    ""
            });
        }
        builder.writeHeader4Sheet(MpDemandExportSheets.PROCESS,
                MpDemandExportSheets.PROCESS_FIXED, rows, null, null);
    }

    // ================================================================== 数据装载

    /** 项目清单：项目号 → 行。 */
    private Map<String, Map<String, Object>> loadProjectByCode() {
        Map<String, Map<String, Object>> map = new LinkedHashMap<String, Map<String, Object>>();
        if (!tableExists("PVA_ProjectList")) {
            return map;
        }
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT ProjectCode, ProjectNo, ProjectName, Pm, Mc, Pc, Phase, Tl, Pdm, ProductGroup "
                        + "FROM dbo.PVA_ProjectList")) {
            String code = str(row.get("ProjectCode"));
            String no = str(row.get("ProjectNo"));
            if (!code.isEmpty()) {
                map.put(code, row);
            }
            if (!no.isEmpty() && !map.containsKey(no)) {
                map.put(no, row);
            }
        }
        return map;
    }

    /**
     * 机种 → 项目清单行。
     * <p>光学投产的「机种」与项目清单的「项目名称」同名，所以按名称匹配。</p>
     */
    private Map<String, Map<String, Object>> loadProjectByModel(
            Map<String, Map<String, Object>> byCode) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<String, Map<String, Object>>();
        if (tableExists("PVA_ProjectList")) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT ProjectCode, ProjectNo, ProjectName, ProjectNameMerged, Pm, Mc, Pc, "
                            + "Phase, Tl, Pdm, ProductGroup FROM dbo.PVA_ProjectList")) {
                String name = str(row.get("ProjectName"));
                if (!name.isEmpty() && !map.containsKey(name)) {
                    map.put(name, row);
                }
                String merged = str(row.get("ProjectNameMerged"));
                if (!merged.isEmpty() && !map.containsKey(merged)) {
                    map.put(merged, row);
                }
            }
        }
        map.putAll(byCode);
        return map;
    }

    /**
     * 库存：按料号汇总（SUM 各仓库）。
     * <p>只取最新版本（MAX(VersionNo)），避免多月叠加。</p>
     */
    private Map<String, Map<String, Object>> loadStockByPn(ExportContext ctx) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<String, Map<String, Object>>();
        if (!tableExists("PVA_RdInventory")) {
            return map;
        }
        String base = "SELECT MaterialNo, MaterialField, StockQty, "
                + "Qty0To30Days, Qty31To60Days, Qty61To90Days, Qty91To180Days, "
                + "Qty181To360Days, Qty361To540Days, QtyOver541Days, VersionNo "
                + "FROM dbo.PVA_RdInventory";
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(base + " WHERE VersionNo = "
                    + "(SELECT MAX(VersionNo) FROM dbo.PVA_RdInventory)");
        } catch (Exception ex) {
            try {
                rows = jdbc.queryForList(base);
            } catch (Exception ignore) {
                return map;
            }
        }
        for (Map<String, Object> row : rows) {
            String pn = str(row.get("MaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            Map<String, Object> acc = map.get(pn);
            if (acc == null) {
                acc = new LinkedHashMap<String, Object>();
                acc.put("mfgStock", BigDecimal.ZERO);
                acc.put("rdStock", BigDecimal.ZERO);
                acc.put("rdPrpo", BigDecimal.ZERO);
                acc.put("rdPo", BigDecimal.ZERO);
                acc.put("mfgPrpo", BigDecimal.ZERO);
                acc.put("mfgPo", BigDecimal.ZERO);
                acc.put("prIcord", BigDecimal.ZERO);
                map.put(pn, acc);
            }
            // PVA_RdInventory 是「研发库存明细」，整表都属于 RD（库位全是研发仓，Rd 字段为空、
            // MaterialField 是物料评估类而非部门）。因此库存全部累加到 RD 侧，
            // MFG 侧需要 MES/SAP 厂内数据源才能填（当前库内没有）。
            acc.put("rdStock", decOrZero(acc.get("rdStock")).add(decOrZero(row.get("StockQty"))));
        }
        ctx.snapshotDate = LocalDate.now().toString();
        return map;
    }

    /** 料号 → 大替代组/优先级（实时计算）。 */
    private Map<String, Map<String, Object>> loadAltByPn() {
        Map<String, Map<String, Object>> map = new LinkedHashMap<String, Map<String, Object>>();
        try {
            for (Map<String, Object> row : altGroupService.computeRows()) {
                map.put(str(row.get("bomMaterialNo")), row);
            }
        } catch (Exception ignore) {
            // 大替代组算不出来不影响其它 Sheet
        }
        return map;
    }

    /** BOM 维护全量行。 */
    private List<Map<String, Object>> loadBomRows() {
        if (!tableExists("BN_BomMaintain")) {
            return new ArrayList<Map<String, Object>>();
        }
        return jdbc.queryForList(
                "SELECT ProjectGroup, MaterialType, ModelName, ProjectCode, ProcessOrPcba, "
                        + "PcbaEvbVer, TopPn, ParentPn, BomMaterialNo, VersionRev, OwnerName, "
                        + "PartType, Description, QtyBom, ScrapRate, Supplier, Remark, AltGroup, "
                        + "Priority, MaterialPhase, RowNo "
                        + "FROM dbo.BN_BomMaintain ORDER BY " + com.pva.mrp.MrpBomService.BOM_MAINTAIN_ORDER_BY);
    }

    // ================================================================== 分组与月汇总

    /** 按「机种 + 项目号」把光学投产行分组，组内按 销售预测/光学投产-DP/瓶颈分配-物料 排序。 */
    private static List<List<Map<String, Object>>> groupDemandRows(List<Map<String, Object>> rows) {
        Map<String, List<Map<String, Object>>> groups =
                new LinkedHashMap<String, List<Map<String, Object>>>();
        for (Map<String, Object> row : rows) {
            String key = str(row.get("modelName")) + "\t" + str(row.get("projectCode"));
            List<Map<String, Object>> g = groups.get(key);
            if (g == null) {
                g = new ArrayList<Map<String, Object>>();
                groups.put(key, g);
            }
            g.add(row);
        }
        List<List<Map<String, Object>>> out = new ArrayList<List<Map<String, Object>>>();
        for (List<Map<String, Object>> g : groups.values()) {
            g.sort((a, b) -> Integer.compare(
                    typeIndex(str(a.get("materialType"))), typeIndex(str(b.get("materialType")))));
            out.add(g);
        }
        return out;
    }

    /** 类型排序：销售预测=0，光学投产-DP=1，瓶颈分配-物料=2，其他=3。 */
    private static int typeIndex(String type) {
        if (TYPE_SALES.equals(type)) {
            return 0;
        }
        if (TYPE_OPTICAL_DP.equals(type)) {
            return 1;
        }
        if (TYPE_BOTTLENECK.equals(type)) {
            return 2;
        }
        return 3;
    }

    private static Map<String, Object> findRowOfType(List<Map<String, Object>> group, String type) {
        for (Map<String, Object> row : group) {
            if (type.equals(str(row.get("materialType")))) {
                return row;
            }
        }
        return null;
    }

    /** 月列标签（mmm-yy），按周区间的起始月去重。 */
    private static List<String> monthLabels(List<Map<String, Object>> periods) {
        List<String> out = new ArrayList<String>();
        Set<String> seen = new LinkedHashSet<String>();
        for (Map<String, Object> p : periods) {
            String text = monthText(p);
            if (text != null && seen.add(text)) {
                out.add(text);
            }
        }
        return out;
    }

    /** 一个周区间 → 所属月份标签（Dec-26）。 */
    private static String monthText(Map<String, Object> period) {
        String label = str(period.get("label"));
        String start = label.split("`")[0];
        int slash = start.indexOf('/');
        if (slash <= 0) {
            return null;
        }
        int month;
        try {
            month = Integer.parseInt(start.substring(0, slash).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        int year = intOf(period.get("year"));
        if (year <= 0) {
            year = LocalDate.now().getYear();
        }
        return MONTH_NAMES[(month - 1 + 12) % 12] + "-" + String.format("%02d", year % 100);
    }

    private static final String[] MONTH_NAMES = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** 单行的月度合计（按 monthLabels 顺序）。 */
    private static List<BigDecimal> monthSums(Map<String, Object> row,
                                              List<Map<String, Object>> periods) {
        List<BigDecimal> sums = new ArrayList<BigDecimal>();
        Map<String, Integer> idxByMonth = new LinkedHashMap<String, Integer>();
        List<?> qty = row.get("qty") instanceof List ? (List<?>) row.get("qty") : null;
        for (int i = 0; i < periods.size(); i++) {
            String text = monthText(periods.get(i));
            if (text == null) {
                continue;
            }
            Integer at = idxByMonth.get(text);
            if (at == null) {
                at = Integer.valueOf(idxByMonth.size());
                idxByMonth.put(text, at);
                sums.add(BigDecimal.ZERO);
            }
            Object v = qty != null && i < qty.size() ? qty.get(i) : null;
            sums.set(at.intValue(), sums.get(at.intValue()).add(decOrZero(v)));
        }
        return sums;
    }

    /** 光学/PCBA 投产按 key 的月度合计。 */
    private static Map<String, List<BigDecimal>> demandMonthMap(ExportContext ctx, boolean pcba) {
        Map<String, List<BigDecimal>> map = new LinkedHashMap<String, List<BigDecimal>>();
        for (Map<String, Object> row : ctx.demandRows) {
            String type = str(row.get("materialType"));
            String model = str(row.get("modelName"));
            // BN_DemandMaintain 只有「机种 + 项目号 + 类型」，没有 PCBA 料号/版本列。
            // 所以光学和 PCBA 的月度合计都按「机种 + 类型」聚合；
            // PCBA 侧再按 BOM 的 PCBA 用量换算（见 bomMonthValues）。
            String key = model + "\t" + type;
            List<BigDecimal> sums = monthSums(row, ctx.periods);
            List<BigDecimal> acc = map.get(key);
            if (acc == null) {
                map.put(key, sums);
            } else {
                for (int i = 0; i < sums.size(); i++) {
                    if (i < acc.size()) {
                        acc.set(i, acc.get(i).add(sums.get(i)));
                    } else {
                        acc.add(sums.get(i));
                    }
                }
            }
        }
        return map;
    }

    private static String pcbaKey(String pcbaNo, String ver, String model, String type) {
        return pcbaNo + "\t" + ver + "\t" + model + "\t" + type;
    }

    /**
     * BOM 维护里某机种的 PCBA/EVB 行。
     *
     * <p>PCBA 的物料类型是 PCBA/EVB，BOM 料号（BomMaterialNo）是挂在 PCBA 半成品下的子件，
     * 而「PCBA/EVB料号」列（ProcessOrPcba）是 504-xxxx 制程端。所以这里取 ProcessOrPcba
     * 作为 PCBA 料号，并按「料号 + 版本」去重（同一 PCBA 只出一行）。</p>
     */
    private static List<Map<String, Object>> pcbaBomOf(ExportContext ctx, String model) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Set<String> seen = new LinkedHashSet<String>();
        for (Map<String, Object> bom : ctx.bomRows) {
            if (!model.equals(str(bom.get("ModelName")))) {
                continue;
            }
            String type = str(bom.get("MaterialType"));
            String process = str(bom.get("ProcessOrPcba"));
            if (!isPcbaOrEvb(type, process)) {
                continue;
            }
            if (process.isEmpty()) {
                continue;
            }
            if (seen.add(process + "\t" + str(bom.get("PcbaEvbVer")))) {
                out.add(bom);
            }
        }
        return out;
    }

    /** 项目清单匹配：优先按机种（=项目名称），再按项目号。 */
    private static Map<String, Object> projectOf(ExportContext ctx, String model, String code) {
        Map<String, Object> p = ctx.projectByModel.get(model);
        if (p != null) {
            return p;
        }
        return code == null || code.isEmpty() ? null : ctx.projectByCode.get(code);
    }

    private static Map<String, Object> stockOf(ExportContext ctx, String pn) {
        return pn == null || pn.isEmpty() ? null : ctx.stockByPn.get(pn);
    }

    private static String stockNum(Map<String, Object> stock, String key) {
        return stock == null ? "0" : numStr(dec(stock.get(key)));
    }

    private static String sumStock(Map<String, Object> stock, String a, String b) {
        if (stock == null) {
            return "0";
        }
        return numStr(decOrZero(stock.get(a)).add(decOrZero(stock.get(b))));
    }

    /**
     * PIC 料号：BOM 里该机种下「制程端 = PIC 名」或 PartType 含 PIC 的第一行。
     * <p>没匹配到返回 null（调用方回退默认值）。</p>
     */
    private static Map<String, Object> picBomOf(ExportContext ctx, String model, String pic) {
        Map<String, Object> fallback = null;
        for (Map<String, Object> bom : ctx.bomRows) {
            if (!model.equals(str(bom.get("ModelName")))) {
                continue;
            }
            String process = str(bom.get("ProcessOrPcba"));
            String partType = str(bom.get("PartType"));
            if (!pic.isEmpty() && pic.equalsIgnoreCase(process)) {
                return bom;
            }
            if (fallback == null
                    && partType.toUpperCase(Locale.ROOT).contains("PIC")) {
                fallback = bom;
            }
        }
        return fallback;
    }

    /**
     * PCB 料号：BOM 行里 280- 开头的 ParentPn/TopPn（PCB 是 280- 前缀）。
     * <p>504- 是 PCBA 半成品本身，不能当 PCB。</p>
     */
    private static String pcbNoOf(Map<String, Object> bom) {
        for (String key : new String[]{"ParentPn", "TopPn"}) {
            String v = str(bom.get(key));
            if (v.startsWith("280-")) {
                return v;
            }
        }
        return "";
    }

    /** 该机种在 BOM 里是否有料号。 */
    private static boolean hasBomOf(ExportContext ctx, String model) {
        for (Map<String, Object> bom : ctx.bomRows) {
            if (model.equals(str(bom.get("ModelName")))) {
                return true;
            }
        }
        return false;
    }

    static boolean isPcbaOrEvb(String materialType, String processOrPcba) {
        String t = materialType == null ? "" : materialType.trim().toUpperCase(Locale.ROOT);
        if ("PCBA".equals(t) || "EVB".equals(t)) {
            return true;
        }
        String p = processOrPcba == null ? "" : processOrPcba.trim().toUpperCase(Locale.ROOT);
        return p.startsWith("504-") || "PCBA".equals(p);
    }

    private static BigDecimal sum(List<BigDecimal> list, int from, int to) {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = Math.max(from, 0); i < Math.min(to, list.size()); i++) {
            total = total.add(list.get(i));
        }
        return total;
    }

    private static String numStr(BigDecimal v) {
        if (v == null) {
            return "0";
        }
        BigDecimal s = v.stripTrailingZeros();
        return s.scale() <= 0 ? s.toBigInteger().toString() : s.toPlainString();
    }

    private static BigDecimal decOrZero(Object o) {
        BigDecimal v = dec(o);
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal dec(Object o) {
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        String s = str(o).replace(",", "");
        if (s.isEmpty() || "-".equals(s) || "NA".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listOf(Object o) {
        return o instanceof List ? (List<Map<String, Object>>) o
                : new ArrayList<Map<String, Object>>();
    }

    private static String requireUser(String user) {
        String uid = user == null ? "" : user.trim();
        if (uid.isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return uid;
    }

    private boolean tableExists(String table) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sys.tables WHERE schema_id=SCHEMA_ID(N'dbo') AND name=?",
                    Integer.class, table);
            return n != null && n.intValue() > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intOf(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}