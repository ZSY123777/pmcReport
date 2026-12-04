package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBundleDrivenSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesVisualGroupSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * 将月集成「产销数据」展开为产销表引擎可读的旧三 Sheet（取数用数据表）：
 * 销售预测 / 投产厂区 / 良率+生产周期（最终表结构不变，只改取数源）。
 * <p>业务分类 Optics ≡ 光学、Module ≡ 模块；Optics/Module 投产厂别 (1000/2000…)
 * 任一行有数据，或「销售预测（厂别）」括号唯一命中某厂，均出对应厂别。</p>
 */
public final class ModelProdSalesBundleSourceAdapter {

    private static final Pattern PLANT_BIZ = Pattern.compile("投产厂别\\s*[（(]\\s*([^）)]+?)\\s*[）)]");
    private static final String BIZ_SALES = "销售预测";
    private static final String BIZ_BOTTLENECK = "瓶颈物料";
    private static final String BIZ_OPTICS_YIELD = "Optics良率";
    private static final String BIZ_MODULE_YIELD = "Module 良率";
    private static final String BIZ_OPTICS_CYCLE = "Optics 周期";
    private static final String BIZ_MODULE_CYCLE = "Module 周期";

    private ModelProdSalesBundleSourceAdapter() {
    }

    /**
     * @param bundleBytes 月集成工作簿（含 Sheet「产销数据」）
     * @param years       产销表动态列年份
     * @return 含「产销数据」+ 合成三 Sheet 的 xlsx
     */
    public static byte[] adapt(byte[] bundleBytes, List<Integer> years) throws Exception {
        try (XSSFWorkbook dest = adaptToWorkbook(bundleBytes, years);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            dest.write(out);
            return out.toByteArray();
        }
    }

    /**
     * 同 {@link #adapt}，直接返回工作簿（调用方负责 close），避免中间再序列化一趟 xlsx。
     */
    public static XSSFWorkbook adaptToWorkbook(byte[] bundleBytes, List<Integer> years) throws Exception {
        if (bundleBytes == null || bundleBytes.length == 0) {
            throw new IllegalArgumentException("月集成文件为空");
        }
        List<Integer> yearList = years == null || years.isEmpty()
                ? ModelProdSalesLayout.parseYears(null)
                : years;
        try (Workbook src = ModelProdSalesPoiBootstrap.openWorkbook(bundleBytes, "月集成适配")) {
            Sheet prod = ModelProdSalesProdSalesDataSupport.findProdSalesSheet(src);
            if (prod == null) {
                throw new IllegalArgumentException("月集成中未找到 Sheet「项目」或「产销数据」");
            }
            XSSFWorkbook dest = new XSSFWorkbook();
            try {
                // 直接落成「项目」，与填写模板一致；已是此名则后续不再改页签
                copySheetWithStyles(prod,
                        dest.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), dest);

                ParsedSource parsed = parseProdSales(prod);
                List<String> monthLabels = buildMonthLabels(yearList);
                List<String> weekLabels = buildWeekLabels(yearList);

                writeSalesForecastSheet(dest, parsed, monthLabels, weekLabels);
                writePlantMasterSheet(dest, parsed, monthLabels, weekLabels);
                writeYieldCycleSheet(dest, parsed, weekLabels);
                return dest;
            } catch (Exception ex) {
                dest.close();
                throw ex;
            }
        }
    }

    private static void writeSalesForecastSheet(XSSFWorkbook dest, ParsedSource parsed,
                                                List<String> monthLabels, List<String> weekLabels) {
        Sheet sheet = dest.createSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
        List<String> headers = new ArrayList<>();
        headers.add(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        headers.add(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        headers.add(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        headers.add(ModelProdSalesSheetLayout.KEY_CONFIG);
        headers.add(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        headers.addAll(monthLabels);
        headers.addAll(weekLabels);
        writeHeader(sheet, 0, headers);

        int rowIdx = 1;
        for (SetBlock set : parsed.sets) {
            Integer salesRow = findSalesBizRow(set);
            if (salesRow == null) {
                continue;
            }
            Row row = sheet.createRow(rowIdx++);
            writeKeys(row, set);
            row.createCell(4).setCellValue(BIZ_SALES);
            fillDynamicFromSource(row, 5, monthLabels, weekLabels, parsed, salesRow, true);
        }
    }

    private static void writePlantMasterSheet(XSSFWorkbook dest, ParsedSource parsed,
                                             List<String> monthLabels, List<String> weekLabels) {
        Sheet sheet = dest.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        List<String> headers = new ArrayList<>();
        headers.add(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        headers.add(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        headers.add(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        headers.add(ModelProdSalesSheetLayout.KEY_CONFIG);
        headers.add(ModelProdSalesConstants.RATIO_HEADER);
        headers.add(ModelProdSalesConstants.COL_PROCESS_CYCLE);
        headers.addAll(monthLabels);
        headers.addAll(weekLabels);
        writeHeader(sheet, 0, headers);

        int rowIdx = 1;
        for (SetBlock set : parsed.sets) {
            Integer bottleneckRow = set.bizRows.get(BIZ_BOTTLENECK);
            Integer opticsCycleRow = set.bizRows.get(BIZ_OPTICS_CYCLE);
            Set<String> plants = detectPlants(parsed, set);
            if (plants.isEmpty()) {
                plants = Set.of("");
            }
            Double cycle = firstNumeric(parsed, opticsCycleRow);
            for (String plant : plants) {
                Row row = sheet.createRow(rowIdx++);
                writeKeys(row, set);
                row.createCell(4).setCellValue(plant == null ? "" : plant);
                if (cycle != null && !cycle.isNaN()) {
                    row.createCell(5).setCellValue(cycle);
                }
                if (bottleneckRow != null) {
                    fillDynamicFromSource(row, 6, monthLabels, weekLabels, parsed, bottleneckRow, true);
                }
            }
        }
    }

    private static void writeYieldCycleSheet(XSSFWorkbook dest, ParsedSource parsed,
                                            List<String> weekLabels) {
        Sheet sheet = dest.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        List<String> headers = new ArrayList<>();
        headers.add(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        headers.add(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        headers.add(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        headers.add(ModelProdSalesSheetLayout.KEY_CONFIG);
        headers.add(ModelProdSalesConstants.COL_ITEM);
        headers.add(ModelProdSalesConstants.COL_PROCESS);
        headers.add(ModelProdSalesConstants.COL_PROCESS_CYCLE);
        headers.add(ModelProdSalesConstants.COL_AVG);
        headers.addAll(weekLabels);
        writeHeader(sheet, 0, headers);

        int rowIdx = 1;
        for (SetBlock set : parsed.sets) {
            rowIdx = writeYieldProcessRow(sheet, rowIdx, set, parsed, weekLabels,
                    BIZ_OPTICS_YIELD, BIZ_OPTICS_CYCLE, ModelProdSalesConstants.PROCESS_OPTICAL);
            rowIdx = writeYieldProcessRow(sheet, rowIdx, set, parsed, weekLabels,
                    BIZ_MODULE_YIELD, BIZ_MODULE_CYCLE, ModelProdSalesConstants.PROCESS_MODULE);
        }
    }

    private static int writeYieldProcessRow(Sheet sheet, int rowIdx, SetBlock set, ParsedSource parsed,
                                           List<String> weekLabels, String yieldBiz, String cycleBiz,
                                           String processName) {
        Integer yieldRow = set.bizRows.get(yieldBiz);
        if (yieldRow == null) {
            return rowIdx;
        }
        Row row = sheet.createRow(rowIdx);
        writeKeys(row, set);
        row.createCell(4).setCellValue("良率");
        row.createCell(5).setCellValue(processName);
        Double cycle = firstNumeric(parsed, set.bizRows.get(cycleBiz));
        if (cycle != null && !cycle.isNaN()) {
            row.createCell(6).setCellValue(cycle);
        }
        double sum = 0;
        int n = 0;
        int col = 8;
        CellStyle percentStyle = null;
        for (String weekLabel : weekLabels) {
            Double v = valueForWeek(parsed, yieldRow, weekLabel, true);
            if (v != null && !v.isNaN()) {
                Cell cell = row.createCell(col);
                cell.setCellValue(v);
                if (percentStyle == null) {
                    percentStyle = sheet.getWorkbook().createCellStyle();
                    percentStyle.setDataFormat(sheet.getWorkbook().createDataFormat().getFormat(
                            ModelProdSalesPercentSupport.YIELD_DISPLAY_FORMAT));
                }
                cell.setCellStyle(percentStyle);
                sum += v;
                n++;
            }
            col++;
        }
        if (n > 0) {
            Cell avg = row.createCell(7);
            avg.setCellValue(sum / n);
            if (percentStyle != null) {
                avg.setCellStyle(percentStyle);
            }
            ModelProdSalesPercentSupport.applyYieldIntegerDisplay(avg);
        }
        return rowIdx + 1;
    }

    private static void fillDynamicFromSource(Row destRow, int startCol,
                                              List<String> monthLabels, List<String> weekLabels,
                                              ParsedSource parsed, int srcRow0, boolean monthThenWeek) {
        int col = startCol;
        if (monthThenWeek) {
            for (String monthLabel : monthLabels) {
                Double v = valueForMonth(parsed, srcRow0, monthLabel);
                if (v != null && !v.isNaN()) {
                    destRow.createCell(col).setCellValue(v);
                }
                col++;
            }
            for (String weekLabel : weekLabels) {
                Double v = valueForWeek(parsed, srcRow0, weekLabel);
                if (v != null && !v.isNaN()) {
                    destRow.createCell(col).setCellValue(v);
                }
                col++;
            }
        }
    }

    private static Double valueForWeek(ParsedSource parsed, int srcRow0, String weekLabel) {
        return valueForWeek(parsed, srcRow0, weekLabel, false);
    }

    private static Double valueForWeek(ParsedSource parsed, int srcRow0, String weekLabel, boolean keepEqual) {
        Integer c = parsed.colByLabel.get(weekLabel);
        if (c != null) {
            return readNumeric(parsed.sheet, srcRow0, c);
        }
        String monthLabel = monthLabelOfWeek(weekLabel);
        if (monthLabel == null) {
            return null;
        }
        Double month = valueForMonth(parsed, srcRow0, monthLabel);
        if (month == null || month.isNaN()) {
            return null;
        }
        return keepEqual ? month : month / ModelProdSalesLayout.WEEKS_PER_MONTH;
    }

    private static Double valueForMonth(ParsedSource parsed, int srcRow0, String monthLabel) {
        Integer c = parsed.colByLabel.get(monthLabel);
        if (c != null) {
            return readNumeric(parsed.sheet, srcRow0, c);
        }
        // 近月仅有周列：四周求和
        double sum = 0;
        int n = 0;
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String week = weekLabelOfMonth(monthLabel, w);
            if (week == null) {
                continue;
            }
            Integer wc = parsed.colByLabel.get(week);
            if (wc == null) {
                continue;
            }
            Double v = readNumeric(parsed.sheet, srcRow0, wc);
            if (v != null && !v.isNaN()) {
                sum += v;
                n++;
            }
        }
        return n > 0 ? sum : null;
    }

    private static String monthLabelOfWeek(String weekLabel) {
        // 26/7/1 → Jul-26
        if (weekLabel == null || weekLabel.isBlank()) {
            return null;
        }
        String[] p = weekLabel.trim().split("/");
        if (p.length < 2) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int year = yy < 100 ? 2000 + yy : yy;
            return ModelProdSalesLayout.monthHeaderText(year, month);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String weekLabelOfMonth(String monthLabel, int weekIndex) {
        Integer ym = parseMonthHeader(monthLabel);
        if (ym == null) {
            return null;
        }
        int year = ym / 100;
        int month = ym % 100;
        return ModelProdSalesLayout.weekHeaderText(year, month, weekIndex);
    }

    private static Integer parseMonthHeader(String monthLabel) {
        if (monthLabel == null || monthLabel.isBlank()) {
            return null;
        }
        String t = monthLabel.trim();
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        for (int i = 0; i < months.length; i++) {
            if (t.regionMatches(true, 0, months[i], 0, 3) && t.length() >= 6 && t.charAt(3) == '-') {
                try {
                    int yy = Integer.parseInt(t.substring(4).trim());
                    int year = yy < 100 ? 2000 + yy : yy;
                    return year * 100 + (i + 1);
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static Set<String> detectPlants(ParsedSource parsed, SetBlock set) {
        Set<String> plants = new LinkedHashSet<>();
        for (Map.Entry<String, Integer> e : set.bizRows.entrySet()) {
            Matcher m = PLANT_BIZ.matcher(e.getKey());
            if (!m.find()) {
                continue;
            }
            if (rowHasAnyDynamicValue(parsed, e.getValue())) {
                String raw = m.group(1) == null ? "" : m.group(1).trim();
                String plantId = ModelProdSalesConstants.resolveConfiguredPlant(
                        raw, ModelProdSalesConstants.activeSalesForecastPlantIds());
                if (plantId == null) {
                    plantId = ModelProdSalesConstants.keepUnknownPlantToken(raw);
                }
                if (plantId != null && !plantId.isEmpty()) {
                    plants.add(plantId);
                }
            }
        }
        // 销售预测（厂别）括号唯一命中也出该厂（与 BundleDrivenSupport 一致）
        if (set != null && set.bizRows != null) {
            for (String biz : set.bizRows.keySet()) {
                String salesPlant = ModelProdSalesConstants.parseExclusiveSalesForecastPlant(biz);
                if (salesPlant != null
                        && !ModelProdSalesConstants.isPublicTailSheet(salesPlant)
                        && !ModelProdSalesConstants.isPublicSheetSlot(salesPlant)) {
                    plants.add(salesPlant);
                    break;
                }
            }
        }
        return plants;
    }

    private static boolean rowHasAnyDynamicValue(ParsedSource parsed, int row0) {
        for (Integer c : parsed.colByLabel.values()) {
            if (c == null || c < parsed.fixedColCount) {
                continue;
            }
            String text = ModelProdSalesCellReader.read(parsed.sheet, row0, c);
            if (ModelProdSalesBundleDrivenSupport.isMeaningfulPlantRatioText(text)) {
                return true;
            }
            Double n = readNumeric(parsed.sheet, row0, c);
            if (n != null && !n.isNaN() && n.doubleValue() != 0.0) {
                return true;
            }
        }
        return false;
    }

    private static Double firstNumeric(ParsedSource parsed, Integer row0) {
        if (row0 == null) {
            return null;
        }
        for (Integer c : parsed.colByLabel.values()) {
            if (c == null || c < parsed.fixedColCount) {
                continue;
            }
            Double n = readNumeric(parsed.sheet, row0, c);
            if (n != null && !n.isNaN()) {
                return n;
            }
        }
        return null;
    }

    private static Double readNumeric(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        if (type == CellType.STRING) {
            String t = cell.getStringCellValue();
            if (t == null || t.isBlank()) {
                return null;
            }
            if (t.contains("%")) {
                return ModelProdSalesPercentSupport.parseToFraction(t);
            }
            try {
                return Double.parseDouble(t.trim().replace(",", ""));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static void writeKeys(Row row, SetBlock set) {
        row.createCell(0).setCellValue(nullToEmpty(set.major));
        row.createCell(1).setCellValue(nullToEmpty(set.model));
        row.createCell(2).setCellValue(nullToEmpty(set.customer));
        row.createCell(3).setCellValue(nullToEmpty(set.config));
    }

    private static void writeHeader(Sheet sheet, int row0, List<String> headers) {
        Row row = sheet.createRow(row0);
        for (int i = 0; i < headers.size(); i++) {
            row.createCell(i).setCellValue(headers.get(i));
        }
    }

    private static List<String> buildMonthLabels(List<Integer> years) {
        List<String> out = new ArrayList<>();
        for (Integer year : years) {
            if (year == null) {
                continue;
            }
            for (int m = 1; m <= ModelProdSalesLayout.MONTHS_PER_YEAR; m++) {
                out.add(ModelProdSalesLayout.monthHeaderText(year, m));
            }
        }
        return out;
    }

    private static List<String> buildWeekLabels(List<Integer> years) {
        List<String> out = new ArrayList<>();
        for (Integer year : years) {
            if (year == null) {
                continue;
            }
            for (int m = 1; m <= ModelProdSalesLayout.MONTHS_PER_YEAR; m++) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    out.add(ModelProdSalesLayout.weekHeaderText(year, m, w));
                }
            }
        }
        return out;
    }

    private static ParsedSource parseProdSales(Sheet sheet) {
        int headerRow0 = findHeaderRow(sheet);
        if (headerRow0 < 0) {
            if (sheet == null || sheet.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1) == null) {
                throw new IllegalArgumentException("表头不对：产销数据里找不到表头，请用该月模板核对后再试");
            }
            throw new IllegalArgumentException(
                    "表头不对：产销数据缺少「机种-DP/MRP / 客户 / 配置 / 业务分类」等必要列");
        }
        Row header = sheet.getRow(headerRow0);
        int modelCol = columnOf(sheet, headerRow0, "机种-DP/MRP");
        int majorCol = columnOf(sheet, headerRow0, "大机种");
        if (majorCol < 0) {
            majorCol = modelCol;
        }
        int customerCol = columnOf(sheet, headerRow0, "客户");
        int configCol = columnOf(sheet, headerRow0, "配置");
        int bizCol = columnOf(sheet, headerRow0, "业务分类");
        if (modelCol < 0 || customerCol < 0 || configCol < 0 || bizCol < 0) {
            throw new IllegalArgumentException(
                    "表头不对：产销数据缺少「机种-DP/MRP / 客户 / 配置 / 业务分类」等必要列");
        }
        Map<String, Integer> colByLabel = new LinkedHashMap<>();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (text != null && !text.isBlank()) {
                colByLabel.putIfAbsent(text.trim(), c);
            }
        }
        List<SetBlock> sets = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int setSize = com.poi.modelprodsales.integrate.ModelProdSalesBizSuiteWalkSupport
                    .suiteLengthAt(sheet, r, bizCol, lastRow);
            if (setSize <= 0) {
                break;
            }
            SetBlock block = new SetBlock();
            block.major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            block.model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            block.customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            block.config = ModelProdSalesCellReader.read(sheet, r, configCol);
            for (int i = 0; i < setSize && r + i <= lastRow; i++) {
                String b = ModelProdSalesCellReader.read(sheet, r + i, bizCol);
                if (b != null && !b.isBlank()) {
                    block.bizRows.put(b.trim(), r + i);
                }
            }
            if (blockHasSalesForecast(block)) {
                sets.add(block);
            }
            r += setSize;
        }
        ParsedSource parsed = new ParsedSource();
        parsed.sheet = sheet;
        parsed.colByLabel = colByLabel;
        parsed.fixedColCount = ModelProdSalesHeaderCatalog.fillFixedCount();
        parsed.sets = sets;
        return parsed;
    }

    /**
     * 先判断表头：配置行（第 14 行）四列都齐就用它；否则取前 40 行里最后一行
     * 「机种-DP/MRP / 客户 / 配置 / 业务分类」都齐的行（第 1 行可能只是表头副本）。
     */
    private static int findHeaderRow(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 40);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (isHeaderRow(sheet, r)) {
                found = r;
            }
        }
        int configured = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        if (isHeaderRow(sheet, configured)) {
            return configured;
        }
        return found;
    }

    private static boolean isHeaderRow(Sheet sheet, int row0) {
        return columnOf(sheet, row0, "机种-DP/MRP") >= 0
                && columnOf(sheet, row0, "客户") >= 0
                && columnOf(sheet, row0, "配置") >= 0
                && columnOf(sheet, row0, "业务分类") >= 0;
    }

    /** 按表头名（含旧名、配置改名）找列，不按固定列号。 */
    private static int columnOf(Sheet sheet, int row0, String name) {
        Row row = sheet == null || row0 < 0 || name == null ? null : sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (text != null && ModelProdSalesHeaderNames.same(name, text)) {
                return c;
            }
        }
        return -1;
    }

    private static void copySheetWithStyles(Sheet src, Sheet dest, Workbook destWb) {
        Map<CellStyle, CellStyle> styleMap = new HashMap<CellStyle, CellStyle>();
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(r);
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            short last = srcRow.getLastCellNum();
            if (last > maxCol) {
                maxCol = last;
            }
            for (int c = 0; c < last; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                copyCell(srcCell, destCell);
                if (srcCell.getCellStyle() != null) {
                    CellStyle destStyle = styleMap.computeIfAbsent(srcCell.getCellStyle(), style -> {
                        CellStyle cloned = destWb.createCellStyle();
                        cloned.cloneStyleFrom(style);
                        return cloned;
                    });
                    destCell.setCellStyle(destStyle);
                }
            }
        }
        for (int c = 0; c < maxCol; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
            dest.setColumnHidden(c, src.isColumnHidden(c));
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress merged = src.getMergedRegion(i);
            dest.addMergedRegion(merged.copy());
        }
        dest.setDisplayGridlines(src.isDisplayGridlines());
        dest.setDefaultColumnWidth(src.getDefaultColumnWidth());
        dest.setDefaultRowHeight(src.getDefaultRowHeight());
        if (src.getPaneInformation() != null && src.getPaneInformation().isFreezePane()) {
            dest.createFreezePane(
                    src.getPaneInformation().getVerticalSplitPosition(),
                    src.getPaneInformation().getHorizontalSplitPosition());
        }
    }

    private static void copyCell(Cell src, Cell dest) {
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            // 跨簿复制：公式缓存的共享字符串索引对新簿无效，且直写公式会清掉缓存，
            // 套识别读空键 → 分厂空表。按源格计算结果落成值。
            copyFormulaAsCachedValue(src, dest);
            return;
        }
        switch (type) {
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case BLANK:
                dest.setBlank();
                break;
            default: {
                String t = ModelProdSalesCellReader.read(
                        src.getSheet(), src.getRowIndex(), src.getColumnIndex());
                if (t != null) {
                    dest.setCellValue(t);
                }
                break;
            }
        }
    }

    private static void copyFormulaAsCachedValue(Cell src, Cell dest) {
        try {
            switch (src.getCachedFormulaResultType()) {
                case NUMERIC:
                    dest.setCellValue(src.getNumericCellValue());
                    return;
                case STRING:
                    dest.setCellValue(src.getStringCellValue());
                    return;
                case BOOLEAN:
                    dest.setCellValue(src.getBooleanCellValue());
                    return;
                default:
                    break;
            }
        } catch (RuntimeException ignored) {
            // 缓存读不出时再按显示文本
        }
        String shown = ModelProdSalesCellReader.read(
                src.getSheet(), src.getRowIndex(), src.getColumnIndex());
        if (shown != null && !shown.isEmpty()) {
            dest.setCellValue(shown);
        } else {
            dest.setBlank();
        }
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }

    private static boolean blockHasSalesForecast(SetBlock block) {
        return findSalesBizRow(block) != null;
    }

    private static Integer findSalesBizRow(SetBlock block) {
        if (block == null || block.bizRows == null) {
            return null;
        }
        Integer exact = block.bizRows.get(BIZ_SALES);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, Integer> e : block.bizRows.entrySet()) {
            if (ModelProdSalesConstants.isSalesForecastBizCategory(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    private static final class ParsedSource {
        Sheet sheet;
        Map<String, Integer> colByLabel;
        int fixedColCount;
        List<SetBlock> sets;
    }

    private static final class SetBlock {
        String major;
        String model;
        String customer;
        String config;
        final Map<String, Integer> bizRows = new LinkedHashMap<>();
    }
}
