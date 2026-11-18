package com.pva.service;

import com.pva.PvaUploadAccess;
import com.pva.bottleneck.BnDemandSummaryMatch;
import com.pva.bottleneck.BnImportBatch;
import com.pva.bottleneck.BnPeriodUtil;
import com.pva.bottleneck.BnUserDataScope;
import com.pva.bottleneck.BnSplitMonthAsyncJob;
import com.pva.bottleneck.BnSplitMonthMeta;
import com.pva.bottleneck.BnSplitMonthService;
import com.pva.bottleneck.BnImportTemplateBuilder;
import com.pva.bottleneck.BottleneckDetailImporter;
import com.pva.bottleneck.BottleneckStyledExporter;
import com.pva.excel.PvaExcelBytes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PvaBottleneckDetailService {

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;

    public PvaBottleneckDetailService(JdbcTemplate jdbcTemplate, PvaViewAllService viewAllService) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
    }

    public Map<String, Object> importExcel(String viewer, MultipartFile file) throws Exception {
        String user = requireUser(viewer);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        PvaExcelBytes.requireExcelFileName(name);
        File tmp = null;
        try {
            tmp = PvaExcelBytes.createImportTempFile(name);
            PvaExcelBytes.copyUploadToTemp(file, tmp);
            Path tmpPath = tmp.toPath();
            try (InputStream in = PvaExcelBytes.openExcelStream(tmpPath)) {
                return new BottleneckDetailImporter(jdbcTemplate).importWorkbook(in, user);
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("读取 Excel 失败：" + ex.getMessage(), ex);
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    public byte[] exportExcel(String viewer) throws Exception {
        String user = requireUser(viewer);
        return new BottleneckStyledExporter(jdbcTemplate).export(user);
    }

    /** 写死表头 + 示例行的上传模板；导入逻辑不变。 */
    public byte[] importTemplate() throws Exception {
        return BnImportTemplateBuilder.build();
    }

    public Map<String, Object> splitMonthMonths(String viewer) {
        String user = requireUser(viewer);
        boolean viewAll = false;
        BnSplitMonthService split = new BnSplitMonthService(jdbcTemplate);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("months", split.listMonthColumns(viewAll, user));
        out.put("defaultMonth", split.earliestMonth(viewAll, user));
        out.put("splitWeeks", BnSplitMonthMeta.weekLabels(jdbcTemplate, viewAll, user));
        out.put("viewAll", Boolean.valueOf(viewAll));
        return out;
    }

    /** 拆月成周：提交后台任务，接口立即返回（不占前台等待时间）。 */
    public Map<String, Object> applySplitMonth(String viewer, String monthLabel) {
        String user = requireUser(viewer);
        requireCanEdit(user);
        BnSplitMonthService splitMonthService = new BnSplitMonthService(jdbcTemplate);
        splitMonthService.assertReadyToSplitMonth(user, monthLabel);
        BnSplitMonthAsyncJob.submit(user, () -> splitMonthService.splitMonth(user, monthLabel));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("async", Boolean.TRUE);
        out.put("status", "running");
        out.put("message", "拆月已在后台执行，完成后将提示您刷新投产计划");
        return out;
    }

    public Map<String, Object> splitMonthJobStatus(String viewer) {
        String user = requireUser(viewer);
        BnSplitMonthAsyncJob.State job = BnSplitMonthAsyncJob.get(user);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", job.status);
        out.put("summary", job.summary);
        out.put("error", job.error);
        return out;
    }

    public List<String> exportWarnings(String viewer) {
        String user = requireUser(viewer);
        return BnDemandSummaryMatch.unmatchedProdPlanModels(jdbcTemplate, user);
    }

    public Map<String, Object> prodPlan(String viewer) {
        String user = requireUser(viewer);
        // 瓶颈明细按 UploadUser 隔离；「PVA 看全部」不在此合并展示或导出多人数据
        boolean viewAll = false;
        List<String> periods = loadProdPlanPeriods(viewAll, user);
        List<Map<String, Object>> baseRows = loadProdPlanBaseRows(viewAll, user);
        Map<String, BigDecimal> qtyMap = loadProdPlanQtyMap(viewAll, user);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < baseRows.size(); i++) {
            Map<String, Object> base = baseRows.get(i);
            int rowNo = ((Number) base.get("RowNo")).intValue();
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("factory", base.get("Factory"));
            item.put("model", base.get("ModelName"));
            item.put("processStage", base.get("ProcessStage"));
            item.put("remark", base.get("Remark"));
            item.put("sheetTitle", base.get("SheetTitle"));
            item.put("rowNo", Integer.valueOf(rowNo));
            String rowUser = viewAll ? String.valueOf(base.get("UploadUser")) : user;
            if (viewAll) {
                item.put("uploadUser", rowUser);
            }
            item.put("groupEnd", Boolean.valueOf(isLastProdPlanModelRow(baseRows, i, viewAll)));
            List<BigDecimal> qty = new ArrayList<BigDecimal>(periods.size());
            for (String period : periods) {
                String key = rowUser + "\t" + rowNo + "\t" + period;
                qty.add(qtyMap.get(key));
            }
            item.put("qty", qty);
            rows.add(item);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("viewAll", Boolean.valueOf(viewAll));
        out.put("periods", periods);
        out.put("periodCaptions", loadProdPlanPeriodCaptions(viewAll, user));
        out.put("rows", rows);
        return out;
    }

    @SuppressWarnings("unchecked")
    public void saveProdPlan(String viewer, Map<String, Object> body) {
        requireCanUpload(viewer);
        String user = requireUser(viewer);
        if (body == null) {
            return;
        }
        Object rowsObj = body.get("rows");
        if (rowsObj instanceof List) {
            for (Object o : (List<Object>) rowsObj) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> row = (Map<String, Object>) o;
                Object rowNoObj = row.get("rowNo");
                if (rowNoObj == null) {
                    continue;
                }
                int rowNo = ((Number) rowNoObj).intValue();
                if (row.containsKey("remark")) {
                    String remark = stringOrEmpty(row.get("remark"));
                    jdbcTemplate.update(
                            "UPDATE dbo.BN_ProdPlan SET Remark=? WHERE UploadUser=? AND RowNo=?",
                            remark.isEmpty() ? null : remark, user, rowNo);
                }
                if (row.containsKey("sheetTitle") && row.get("model") != null) {
                    String model = String.valueOf(row.get("model")).trim();
                    String title = truncateSheetTitle(stringOrEmpty(row.get("sheetTitle")));
                    jdbcTemplate.update(
                            "UPDATE dbo.BN_ProdPlan SET SheetTitle=? WHERE UploadUser=? AND ModelName=?",
                            title.isEmpty() ? null : title, user, model);
                }
            }
        }
        Object capsObj = body.get("periodCaptions");
        if (capsObj instanceof List) {
            for (Object o : (List<Object>) capsObj) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> cap = (Map<String, Object>) o;
                Object colObj = cap.get("periodColNo");
                if (colObj == null) {
                    continue;
                }
                int col = ((Number) colObj).intValue();
                String r2 = stringOrEmpty(cap.get("row2"));
                String r3 = stringOrEmpty(cap.get("row3"));
                jdbcTemplate.update(
                        "UPDATE dbo.BN_ProdPlan SET PeriodRow2Caption=?, PeriodRow3Caption=? "
                                + "WHERE UploadUser=? AND PeriodColNo=?",
                        r2.isEmpty() ? null : r2, r3.isEmpty() ? null : r3, user, col);
            }
        }
    }

    private List<Map<String, Object>> loadProdPlanPeriodCaptions(boolean viewAll, String user) {
        String alias = "t";
        String sql = "SELECT " + alias + ".PeriodColNo, MAX(" + alias + ".PeriodLabel) AS PeriodLabel, "
                + "MAX(" + alias + ".PeriodRow2Caption) AS Row2, MAX(" + alias + ".PeriodRow3Caption) AS Row3 "
                + "FROM dbo.BN_ProdPlan " + alias
                + (viewAll ? " WHERE " + BnUserDataScope.activeBatchForViewAll(alias)
                : " WHERE " + alias + ".UploadUser=?" + BnUserDataScope.activeBatchFilterAliased(jdbcTemplate, alias))
                + " AND " + alias + ".PeriodColNo IS NOT NULL "
                + "GROUP BY " + alias + ".PeriodColNo ORDER BY " + alias + ".PeriodColNo";
        List<Map<String, Object>> list = viewAll
                ? jdbcTemplate.queryForList(sql)
                : BnImportBatch.isEnabled(jdbcTemplate)
                ? jdbcTemplate.queryForList(sql, user, user)
                : jdbcTemplate.queryForList(sql, user);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("periodColNo", row.get("PeriodColNo"));
            item.put("periodLabel", row.get("PeriodLabel"));
            item.put("row2", row.get("Row2"));
            item.put("row3", row.get("Row3"));
            out.add(item);
        }
        return out;
    }

    private static String stringOrEmpty(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String truncateSheetTitle(String raw) {
        if (raw.isEmpty()) {
            return "";
        }
        return raw.length() > 31 ? raw.substring(0, 31) : raw;
    }

    private void requireCanUpload(String viewer) {
        if (PvaUploadAccess.canUpload(viewer) || viewAllService.canEditMcData(viewer)) {
            return;
        }
        throw new IllegalArgumentException("当前账号无上传/编辑权限");
    }

    private List<String> loadProdPlanPeriods(boolean viewAll, String user) {
        String alias = "t";
        String sql = "SELECT DISTINCT " + alias + ".PeriodLabel, " + alias + ".PeriodColNo FROM dbo.BN_ProdPlan "
                + alias + " WHERE " + alias + ".PeriodLabel IS NOT NULL AND LTRIM(RTRIM(" + alias + ".PeriodLabel))<>''"
                + " AND " + alias + ".PeriodColNo IS NOT NULL AND " + alias + ".PeriodColNo > 0"
                + (viewAll ? " AND " + BnUserDataScope.activeBatchForViewAll(alias)
                : " AND " + alias + ".UploadUser=?" + BnUserDataScope.activeBatchFilterAliased(jdbcTemplate, alias))
                + " ORDER BY " + alias + ".PeriodColNo, " + alias + ".PeriodLabel";
        List<Map<String, Object>> list = viewAll
                ? jdbcTemplate.queryForList(sql)
                : BnImportBatch.isEnabled(jdbcTemplate)
                ? jdbcTemplate.queryForList(sql, user, user)
                : jdbcTemplate.queryForList(sql, user);
        List<String> periods = new ArrayList<String>();
        for (Map<String, Object> row : list) {
            periods.add(BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel"))));
        }
        return periods;
    }

    private List<Map<String, Object>> loadProdPlanBaseRows(boolean viewAll, String user) {
        String alias = "t";
        String sql =                 "SELECT " + alias + ".RowNo, " + alias + ".Factory, " + alias + ".ModelName, "
                + alias + ".ProcessStage, MAX(" + alias + ".Remark) AS Remark, MAX(" + alias + ".SheetTitle) AS SheetTitle"
                + (viewAll ? ", " + alias + ".UploadUser" : "")
                + " FROM dbo.BN_ProdPlan " + alias
                + (viewAll ? " WHERE " + BnUserDataScope.activeBatchForViewAll(alias)
                : " WHERE " + alias + ".UploadUser=?" + BnUserDataScope.activeBatchFilterAliased(jdbcTemplate, alias))
                + " GROUP BY " + (viewAll ? alias + ".UploadUser, " : "") + alias + ".RowNo, " + alias + ".Factory, "
                + alias + ".ModelName, " + alias + ".ProcessStage"
                + " ORDER BY " + (viewAll ? alias + ".UploadUser, " : "") + alias + ".RowNo";
        return viewAll
                ? jdbcTemplate.queryForList(sql)
                : BnImportBatch.isEnabled(jdbcTemplate)
                ? jdbcTemplate.queryForList(sql, user, user)
                : jdbcTemplate.queryForList(sql, user);
    }

    private static boolean isLastProdPlanModelRow(List<Map<String, Object>> rows, int index, boolean viewAll) {
        if (index >= rows.size() - 1) {
            return true;
        }
        return !prodPlanGroupKey(rows.get(index), viewAll).equals(prodPlanGroupKey(rows.get(index + 1), viewAll));
    }

    private static String prodPlanGroupKey(Map<String, Object> row, boolean viewAll) {
        String model = String.valueOf(row.get("ModelName"));
        if (!viewAll) {
            return model;
        }
        return String.valueOf(row.get("UploadUser")) + "\t" + model;
    }

    private Map<String, BigDecimal> loadProdPlanQtyMap(boolean viewAll, String user) {
        String alias = "t";
        String sql = "SELECT " + alias + ".UploadUser, " + alias + ".RowNo, " + alias + ".PeriodLabel, "
                + alias + ".QtyValue FROM dbo.BN_ProdPlan " + alias
                + (viewAll ? " WHERE " + BnUserDataScope.activeBatchForViewAll(alias)
                : " WHERE " + alias + ".UploadUser=?" + BnUserDataScope.activeBatchFilterAliased(jdbcTemplate, alias));
        List<Map<String, Object>> list = viewAll
                ? jdbcTemplate.queryForList(sql)
                : BnImportBatch.isEnabled(jdbcTemplate)
                ? jdbcTemplate.queryForList(sql, user, user)
                : jdbcTemplate.queryForList(sql, user);
        Map<String, BigDecimal> map = new HashMap<String, BigDecimal>((int) (list.size() / 0.75f) + 1);
        for (Map<String, Object> row : list) {
            String period = BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel")));
            String key = String.valueOf(row.get("UploadUser")) + "\t"
                    + row.get("RowNo") + "\t" + period;
            Object val = row.get("QtyValue");
            if (val instanceof BigDecimal) {
                map.put(key, (BigDecimal) val);
            } else if (val != null) {
                map.put(key, new BigDecimal(String.valueOf(val)));
            }
        }
        return map;
    }

    public Map<String, Object> scope(String viewer) {
        String user = requireUser(viewer);
        Map<String, Object> out = viewAllService.scope(user);
        out.put("canUpload", Boolean.TRUE);
        out.put("viewAll", Boolean.FALSE);
        out.put("label", user + " · 瓶颈明细仅本人（上传/导出均按 " + user + "）");
        return out;
    }

    private static String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return user;
    }

    private void requireCanEdit(String viewer) {
        if (viewAllService.canEditMcData(viewer) || PvaUploadAccess.canUpload(viewer)) {
            return;
        }
        throw new IllegalArgumentException("「看全部」账号只读，不能执行拆月成周");
    }
}
