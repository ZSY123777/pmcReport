package com.pva.mrp;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 库存原始表上传：临时料号库存 / 临时料号PO / PIC OPO。每次全表替换。
 */
@Service
public class MrpInvUploadService {

    private static final Logger log = LoggerFactory.getLogger(MrpInvUploadService.class);

    public static final String KIND_TEMP_STOCK = "tempStock";
    public static final String KIND_TEMP_PO = "tempPo";
    public static final String KIND_PIC_OPO = "picOpo";

    private final JdbcTemplate jdbc;
    private final MrpInvSchema schema;
    private final MrpInvMergeService mergeService;
    private final DataFormatter formatter = new DataFormatter(Locale.ROOT);

    public MrpInvUploadService(JdbcTemplate jdbc, MrpInvSchema schema, MrpInvMergeService mergeService) {
        this.jdbc = jdbc;
        this.schema = schema;
        this.mergeService = mergeService;
    }

    public Map<String, Object> status() {
        schema.ensureTables();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tempStock", tableStatus("mrp_temp_part_stock"));
        out.put("tempPo", tableStatus("mrp_temp_part_po"));
        out.put("picOpo", tableStatus("mrp_pic_opo"));
        out.put("sap", sapStatus());
        out.put("mes", countSafe(
                "SELECT COUNT(1) FROM dbo.BN_InventoryBlock WHERE UploadUser=N'@库存禁用统一'"));
        out.put("location", countSafe(
                "SELECT COUNT(1) FROM dbo.BN_LocationOwner WHERE UploadUser=N'@库位归属统一'"));
        return out;
    }

    public Map<String, Object> preview(String kind, int page, int size) {
        schema.ensureTables();
        String table = tableOf(kind);
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 200);
        int offset = (p - 1) * s;
        Integer total = jdbc.queryForObject("SELECT COUNT(1) FROM dbo." + table, Integer.class);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo." + table + " ORDER BY id OFFSET " + offset
                        + " ROWS FETCH NEXT " + s + " ROWS ONLY");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("kind", kind);
        out.put("total", total == null ? 0 : total.intValue());
        out.put("page", Integer.valueOf(p));
        out.put("size", Integer.valueOf(s));
        out.put("rows", rows);
        return out;
    }

    public Map<String, Object> ingest(String kind, MultipartFile file, String operator) throws Exception {
        schema.ensureTables();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请上传 Excel");
        }
        PvaExcelBytes.requireExcelFileName(file.getOriginalFilename());
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.xlsx";
        byte[] plain = PvaExcelBytes.decryptViaPythonIfNeeded(file.getBytes(), name);
        int rows;
        if (KIND_TEMP_STOCK.equals(kind)) {
            rows = ingestTempStock(plain, name, operator);
        } else if (KIND_TEMP_PO.equals(kind)) {
            rows = ingestTempPo(plain, name, operator);
        } else if (KIND_PIC_OPO.equals(kind)) {
            rows = ingestPicOpo(plain, name, operator);
        } else {
            throw new IllegalArgumentException("不支持的上传类型：" + kind);
        }
        mergeService.invalidate();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("kind", kind);
        out.put("rows", Integer.valueOf(rows));
        out.put("fileName", name);
        log.info("mrp inv upload kind={} rows={} file={} by={}", kind, rows, name, operator);
        return out;
    }

    private int ingestTempStock(byte[] bytes, String fileName, String operator) throws Exception {
        List<Map<String, String>> raw = readSheet(bytes, "临时料号库存",
                new String[] {"PartNo", "Qty", "StockName"});
        List<Object[]> batch = new ArrayList<Object[]>();
        for (Map<String, String> r : raw) {
            String part = trim(r.get("PartNo"));
            if (!MrpInvPartNo.usable(part)) {
                continue;
            }
            String stockName = trim(r.get("StockName"));
            String plant = MrpInvPartNo.plantOfTempStock(r.get("工厂"), stockName);
            batch.add(new Object[] {
                    plant, trim(r.get("LotCode")), trim(r.get("ParentLotCode")), trim(r.get("RootLotCode")),
                    part, trim(r.get("Rev")), trim(r.get("Summary")), decimal(r.get("Qty")),
                    stockName, trim(r.get("StockAreaName")), trim(r.get("StockLocationName")),
                    trim(r.get("UserName")), trim(r.get("JobNum")), trim(r.get("SupplierSN")),
                    trim(r.get("SupplierName")), trim(r.get("OrderNo")), trim(r.get("StockOpTypeName")),
                    trim(r.get("StockFormName")), trim(r.get("StockFormDocDate")), trim(r.get("OaFormNo")),
                    trim(r.get("WmsDocNo")), trim(r.get("PoNo")), trim(r.get("PoLineNo")),
                    firstText(r, "CreatTime", "CreateTime"),
                    operator, fileName
            });
        }
        replace("mrp_temp_part_stock",
                "INSERT INTO dbo.mrp_temp_part_stock (plant,lot_code,parent_lot_code,root_lot_code,part_no,rev,summary,qty,"
                        + "stock_name,stock_area_name,stock_location_name,user_name,job_num,supplier_sn,supplier_name,"
                        + "order_no,stock_op_type_name,stock_form_name,stock_form_doc_date,oa_form_no,wms_doc_no,po_no,"
                        + "po_line_no,creat_time,upload_user,source_file) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                batch);
        return batch.size();
    }

    private int ingestTempPo(byte[] bytes, String fileName, String operator) throws Exception {
        List<Map<String, String>> raw = readSheet(bytes, "临时料号PO",
                new String[] {"采购订单", "物料描述", "未清数量"});
        List<Object[]> batch = new ArrayList<Object[]>();
        for (Map<String, String> r : raw) {
            String po = trim(firstText(r, "采购订单", "采购凭证"));
            String desc = trim(r.get("物料描述"));
            String mat = MrpInvPartNo.fromPoDesc(firstText(r, "物料号", "物料"), desc);
            if (!StringUtils.hasText(po) && !MrpInvPartNo.usable(mat)) {
                continue;
            }
            if (!MrpInvPartNo.usable(mat) && !StringUtils.hasText(po)) {
                continue;
            }
            if (StringUtils.hasText(mat) && !MrpInvPartNo.usable(mat)) {
                mat = "";
            }
            if (!MrpInvPartNo.usable(mat)) {
                continue;
            }
            batch.add(new Object[] {
                    trim(r.get("项目")), trim(firstText(r, "公司代码", "工厂")), trim(r.get("年")), trim(r.get("月")),
                    trim(r.get("PO创建日期")), trim(r.get("审批状态")), trim(r.get("行项目号")), po, mat,
                    trim(r.get("版本号")), desc, trim(r.get("供应商代码")), trim(r.get("供应商名称")),
                    trim(r.get("交货日期")), decimal(r.get("采购订单数量")), decimal(r.get("USD总额")),
                    decimal(r.get("本位币材料总额")), decimal(r.get("已交货数量")), decimal(r.get("未清数量")),
                    decimal(r.get("净价")), trim(r.get("货币")), decimal(r.get("本位币汇率")),
                    trim(r.get("创建人员名称")), trim(r.get("PR申请人")), trim(r.get("PR凭证日期")),
                    trim(r.get("PR行项目号")), trim(r.get("采购申请单号")), trim(r.get("PR创建人")),
                    trim(r.get("类别")), trim(r.get("一级品类")), trim(r.get("二级品类")), trim(r.get("三级品类")),
                    trim(r.get("税码")), trim(r.get("成本中心")), trim(r.get("总账科目")),
                    operator, fileName
            });
        }
        replace("mrp_temp_part_po",
                "INSERT INTO dbo.mrp_temp_part_po (project_no,company_code,po_year,po_month,po_create_date,approve_status,"
                        + "po_line,po_no,material_no,version_no,material_desc,vendor_code,vendor_name,delivery_date,po_qty,"
                        + "usd_amt,local_amt,delivered_qty,open_qty,net_price,currency,exchange_rate,creator_name,pr_applicant,"
                        + "pr_doc_date,pr_line,pr_no,pr_creator,category,cat_l1,cat_l2,cat_l3,tax_code,cost_center,gl_account,"
                        + "upload_user,source_file) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                batch);
        return batch.size();
    }

    private int ingestPicOpo(byte[] bytes, String fileName, String operator) throws Exception {
        List<Map<String, String>> raw = readSheet(bytes, "PIC OPO",
                new String[] {"物料", "仍要交货(数量)", "采购凭证"});
        List<Object[]> batch = new ArrayList<Object[]>();
        for (Map<String, String> r : raw) {
            String mat = trim(firstText(r, "物料", "物料号"));
            if (!MrpInvPartNo.usable(mat) || "物料".equals(mat)) {
                continue;
            }
            String plant = trim(r.get("工厂"));
            String loc = trim(firstText(r, "库存地点", "库位"));
            batch.add(new Object[] {
                    trim(r.get("凭证日期")), trim(r.get("项目")), trim(firstText(r, "采购凭证", "采购订单")),
                    plant, mat, trim(firstText(r, "短文本", "物料描述")),
                    trim(r.get("供应商/供应工厂")), trim(r.get("供应商名称")),
                    decimal(r.get("采购订单数量")), trim(r.get("订单单位")), trim(firstText(r, "货币", "币种")),
                    decimal(r.get("净价")), decimal(r.get("价格单位")), loc,
                    decimal(firstText(r, "仍要交货(数量)", "仍要交货数量")),
                    decimal(firstText(r, "仍要交货(价值)", "仍要交货价值")),
                    trim(r.get("税码")), trim(r.get("删除标识")), trim(r.get("采购组")), trim(r.get("采购组织")),
                    trim(r.get("线别")), plant + loc, operator, fileName
            });
        }
        replace("mrp_pic_opo",
                "INSERT INTO dbo.mrp_pic_opo (doc_date,item_no,po_no,plant,material_no,short_text,vendor_plant,vendor_name,"
                        + "po_qty,order_unit,currency,net_price,price_unit,storage_location,open_qty,open_value,tax_code,"
                        + "delete_flag,purchase_group,purchase_org,line_side,aux_key,upload_user,source_file) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                batch);
        return batch.size();
    }

    private List<Map<String, String>> readSheet(byte[] bytes, String preferSheet, String[] mustHeaders)
            throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            Sheet sheet = findSheet(wb, preferSheet, mustHeaders, evaluator);
            if (sheet == null) {
                throw new IllegalArgumentException("没找到数据页，请确认表头含：" + join(mustHeaders));
            }
            int headerRow = findHeaderRow(sheet, mustHeaders, evaluator);
            if (headerRow < 0) {
                throw new IllegalArgumentException("没识别到表头，请确认含：" + join(mustHeaders));
            }
            Map<Integer, String> headers = readHeader(sheet.getRow(headerRow), evaluator);
            List<Map<String, String>> out = new ArrayList<Map<String, String>>();
            int last = sheet.getLastRowNum();
            for (int i = headerRow + 1; i <= last; i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<String, String>();
                boolean any = false;
                for (Map.Entry<Integer, String> e : headers.entrySet()) {
                    String v = cellText(row.getCell(e.getKey().intValue()), evaluator);
                    if (StringUtils.hasText(v)) {
                        values.put(e.getValue(), v);
                        any = true;
                    }
                }
                if (any) {
                    out.add(values);
                }
            }
            return out;
        }
    }

    private Sheet findSheet(Workbook wb, String prefer, String[] must, FormulaEvaluator evaluator) {
        Sheet named = wb.getSheet(prefer);
        if (named != null && findHeaderRow(named, must, evaluator) >= 0) {
            return named;
        }
        Sheet best = null;
        int bestHits = -1;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            int row = findHeaderRow(s, must, evaluator);
            if (row < 0) {
                continue;
            }
            int hits = headerHits(s.getRow(row), must, evaluator);
            if (hits > bestHits) {
                bestHits = hits;
                best = s;
            }
        }
        return best;
    }

    private int findHeaderRow(Sheet sheet, String[] must, FormulaEvaluator evaluator) {
        int last = Math.min(sheet.getLastRowNum(), 15);
        int best = -1;
        int bestHits = 0;
        for (int i = 0; i <= last; i++) {
            int hits = headerHits(sheet.getRow(i), must, evaluator);
            if (hits > bestHits) {
                bestHits = hits;
                best = i;
            }
        }
        return bestHits >= Math.min(2, must.length) ? best : -1;
    }

    private int headerHits(Row row, String[] must, FormulaEvaluator evaluator) {
        if (row == null) {
            return 0;
        }
        Map<Integer, String> headers = readHeader(row, evaluator);
        int hits = 0;
        for (String m : must) {
            for (String h : headers.values()) {
                if (m.equalsIgnoreCase(h) || h.contains(m)) {
                    hits++;
                    break;
                }
            }
        }
        return hits;
    }

    private Map<Integer, String> readHeader(Row row, FormulaEvaluator evaluator) {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        if (row == null) {
            return out;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String v = cellText(row.getCell(c), evaluator);
            if (StringUtils.hasText(v)) {
                out.put(Integer.valueOf(c), v.trim());
            }
        }
        return out;
    }

    private String cellText(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        try {
            return formatter.formatCellValue(cell, evaluator).trim();
        } catch (Exception e) {
            return formatter.formatCellValue(cell).trim();
        }
    }

    private void replace(String table, String sql, List<Object[]> batch) {
        jdbc.execute("TRUNCATE TABLE dbo." + table);
        if (batch.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(sql, batch);
    }

    private Map<String, Object> tableStatus(String table) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("rows", countSafe("SELECT COUNT(1) FROM dbo." + table));
        try {
            List<Map<String, Object>> last = jdbc.queryForList(
                    "SELECT TOP 1 upload_user, upload_time, source_file FROM dbo." + table
                            + " ORDER BY id DESC");
            if (!last.isEmpty()) {
                m.putAll(last.get(0));
            }
        } catch (Exception ignored) {
            // table just created
        }
        return m;
    }

    private Map<String, Object> sapStatus() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        try {
            String ver = jdbc.queryForObject("SELECT MAX(VersionNo) FROM dbo.SAP_INVENTORY", String.class);
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM dbo.SAP_INVENTORY WHERE VersionNo=?", Integer.class, ver);
            m.put("version", ver);
            m.put("rows", n == null ? 0 : n.intValue());
        } catch (Exception e) {
            m.put("version", "");
            m.put("rows", 0);
        }
        return m;
    }

    private int countSafe(String sql) {
        try {
            Integer n = jdbc.queryForObject(sql, Integer.class);
            return n == null ? 0 : n.intValue();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String tableOf(String kind) {
        if (KIND_TEMP_STOCK.equals(kind)) {
            return "mrp_temp_part_stock";
        }
        if (KIND_TEMP_PO.equals(kind)) {
            return "mrp_temp_part_po";
        }
        if (KIND_PIC_OPO.equals(kind)) {
            return "mrp_pic_opo";
        }
        throw new IllegalArgumentException("不支持的类型：" + kind);
    }

    private static String firstText(Map<String, String> r, String... keys) {
        for (String k : keys) {
            String v = r.get(k);
            if (StringUtils.hasText(v)) {
                return v;
            }
        }
        return "";
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static BigDecimal decimal(String s) {
        if (!StringUtils.hasText(s)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s.trim().replace(",", ""));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                sb.append(" / ");
            }
            sb.append(a[i]);
        }
        return sb.toString();
    }
}
