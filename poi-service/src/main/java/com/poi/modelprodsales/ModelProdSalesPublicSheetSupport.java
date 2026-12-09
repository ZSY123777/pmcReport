package com.poi.modelprodsales;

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
import java.util.List;
import java.util.Map;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesFinalWorkbookTrimSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantSheetRenameSupport;

/**
 * 公共区按 Sheet 拆分 / 合并：上传时抽成单 Sheet 文件覆盖落库，导出时再合并。
 */
public final class ModelProdSalesPublicSheetSupport {

    private ModelProdSalesPublicSheetSupport() {
    }

    public static final class SheetBlob {
        private final String sheetName;
        private final byte[] bytes;

        public SheetBlob(String sheetName, byte[] bytes) {
            this.sheetName = sheetName;
            this.bytes = bytes;
        }

        public String getSheetName() {
            return sheetName;
        }

        public byte[] getBytes() {
            return bytes;
        }
    }

    /**
     * 从上传工作簿抽出指定坑位 Sheet。
     * Sheet 名须精确匹配或包含坑位名（如 {@code PCS_DP_DETAIL}）；
     * <strong>不再</strong>因「只有一个 Sheet」而放行无名匹配——缺名一律报错并列出当前 Sheet。
     */
    public static SheetBlob extractSheetForSlot(byte[] workbookBytes, String slotSheetName) throws Exception {
        if (slotSheetName == null || slotSheetName.isBlank()) {
            throw new IllegalArgumentException("坑位 Sheet 名不能为空");
        }
        String target = slotSheetName.trim();
        try (Workbook src = ModelProdSalesPoiBootstrap.openWorkbook(workbookBytes, "公共区坑位上传")) {
            List<String> names = new ArrayList<>();
            Map<String, Sheet> byName = new LinkedHashMap<>();
            for (int i = 0; i < src.getNumberOfSheets(); i++) {
                Sheet sheet = src.getSheetAt(i);
                String name = sheet.getSheetName();
                if (name == null || name.isBlank()) {
                    continue;
                }
                if (ModelProdSalesConstants.isGeneratedOutputSheet(name)) {
                    continue;
                }
                String trimmed = name.trim();
                names.add(trimmed);
                byName.putIfAbsent(trimmed, sheet);
            }
            String picked = ModelProdSalesConstants.pickSheetNameForSlot(names, target);
            Sheet matched = picked != null ? byName.get(picked) : null;
            if (matched == null) {
                throw new IllegalArgumentException(missingSlotSheetMessage(target, names));
            }
            if (ModelProdSalesConstants.isPublicTailSheet(target) && src instanceof XSSFWorkbook) {
                // 5001 原样透传：不逐格拷贝（cloneStyleFrom 会丢掉主题色/条件格式/页签色）
                return new SheetBlob(target, keepOnlySheet(src, matched, target));
            }
            return new SheetBlob(target, toSingleSheetWorkbook(src, matched, target));
        }
    }

    /** 缺坑位 Sheet 时的重点提示（含当前文件内 Sheet 清单） */
    static String missingSlotSheetMessage(String target, List<String> foundNames) {
        String found;
        if (foundNames == null || foundNames.isEmpty()) {
            found = "（无可用 Sheet）";
        } else {
            found = String.join("、", foundNames);
        }
        return "【缺少必需 Sheet】未找到名为「" + target + "」的工作表。"
                + "当前文件中的 Sheet：" + found + "。"
                + "请将目标工作表重命名为「" + target + "」（或名称中包含 " + target + "）后再上传；"
                + "也可先点「下载模板」按标准表头整理。";
    }

    /** 从上传工作簿抽出全部 Sheet，每个变成独立单 Sheet xlsx */
    public static List<SheetBlob> extractAllSheets(byte[] workbookBytes) throws Exception {
        List<SheetBlob> out = new ArrayList<>();
        try (Workbook src = ModelProdSalesPoiBootstrap.openWorkbook(workbookBytes, "公共区上传")) {
            for (int i = 0; i < src.getNumberOfSheets(); i++) {
                Sheet sheet = src.getSheetAt(i);
                String name = sheet.getSheetName();
                if (name == null || name.isBlank()) {
                    continue;
                }
                if (ModelProdSalesConstants.isGeneratedOutputSheet(name)) {
                    continue;
                }
                out.add(new SheetBlob(name.trim(), toSingleSheetWorkbook(src, sheet, name.trim())));
            }
        }
        return out;
    }

    /** 将多个公共单 Sheet 文件合并成一个工作簿（同名保留先出现的） */
    public static byte[] mergePublicSheets(List<byte[]> singleSheetWorkbooks) throws Exception {
        try (XSSFWorkbook dest = mergePublicSheetsToWorkbook(singleSheetWorkbooks);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            dest.write(bos);
            return bos.toByteArray();
        }
    }

    /**
     * 生成收尾：把公共坑位挂到已生成终表后面。
     * <ul>
     *   <li>终表整本原样保留（公式、列组合、分厂页都不重拷）</li>
     *   <li>只把公共尾页（如 5001）追加进去；PCS_DP_DETAIL 不进终表；空 5001 不挂</li>
     *   <li>公共尾页排到最后</li>
     * </ul>
     */
    public static byte[] appendPublicTailToFinal(byte[] finalBytes, List<byte[]> publicSingleSheets)
            throws Exception {
        if (finalBytes == null || finalBytes.length == 0) {
            return finalBytes;
        }
        if (publicSingleSheets == null || publicSingleSheets.isEmpty()) {
            return finalBytes;
        }
        XSSFWorkbook publicWb = null;
        Workbook resultWb = null;
        try {
            publicWb = mergePublicSheetsToWorkbook(publicSingleSheets);
            stripNonFinalPublicSheets(publicWb);
            ModelProdSalesFinalWorkbookTrimSupport.dropEmpty5001(publicWb);
            if (publicWb.getNumberOfSheets() <= 0
                    || (publicWb.getNumberOfSheets() == 1
                    && "Sheet1".equals(publicWb.getSheetName(0))
                    && !sheetHasAnyPayload(publicWb.getSheetAt(0)))) {
                return finalBytes;
            }
            resultWb = ModelProdSalesPoiBootstrap.openWorkbook(finalBytes, "终表挂公共坑位");
            // 终表为底只追加公共页，避免整本重拷把公式落成数值、列组合被清掉
            ModelProdSalesWorkbookMergeSupport.appendSheetsOnto(resultWb, publicWb);
            movePublicTailSheetsToEnd(resultWb);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                resultWb.write(bos);
                return bos.toByteArray();
            }
        } finally {
            if (resultWb != null) {
                try {
                    resultWb.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
            if (publicWb != null) {
                try {
                    publicWb.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
        }
    }

    /** 终表只要透传尾页（5001）；PCS_DP_DETAIL 等生成时不保留。 */
    private static void stripNonFinalPublicSheets(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (ModelProdSalesConstants.isPublicTailSheet(name)) {
                continue;
            }
            wb.removeSheetAt(i);
        }
    }

    private static void movePublicTailSheetsToEnd(Workbook wb) {
        if (wb == null) {
            return;
        }
        List<String> tails = new ArrayList<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (ModelProdSalesConstants.isPublicTailSheet(name)) {
                tails.add(name);
            }
        }
        int last = wb.getNumberOfSheets() - 1;
        for (String name : tails) {
            int idx = wb.getSheetIndex(name);
            if (idx >= 0 && idx != last) {
                wb.setSheetOrder(name, last);
            }
        }
    }

    private static boolean sheetHasAnyPayload(Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                CellType type = cell.getCellType();
                if (type == CellType.FORMULA || type == CellType.NUMERIC || type == CellType.BOOLEAN) {
                    return true;
                }
                if (type == CellType.STRING) {
                    String text = cell.getStringCellValue();
                    if (text != null && !text.trim().isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 同 {@link #mergePublicSheets}，返回工作簿（调用方 close）。 */
    public static XSSFWorkbook mergePublicSheetsToWorkbook(List<byte[]> singleSheetWorkbooks) throws Exception {
        XSSFWorkbook dest = null;
        List<Workbook> toClose = new ArrayList<>();
        try {
            List<Workbook> sources = new ArrayList<>();
            if (singleSheetWorkbooks != null) {
                int idx = 0;
                for (byte[] bytes : singleSheetWorkbooks) {
                    if (bytes == null || bytes.length == 0) {
                        continue;
                    }
                    idx++;
                    sources.add(ModelProdSalesPoiBootstrap.openWorkbook(bytes, "公共Sheet#" + idx));
                }
            }
            int passIdx = -1;
            for (int i = 0; i < sources.size(); i++) {
                Workbook w = sources.get(i);
                if (!(w instanceof XSSFWorkbook)) {
                    continue;
                }
                for (int s = 0; s < w.getNumberOfSheets(); s++) {
                    if (ModelProdSalesConstants.isPublicTailSheet(w.getSheetName(s))) {
                        dest = (XSSFWorkbook) w;
                        passIdx = i;
                        break;
                    }
                }
                if (dest != null) {
                    break;
                }
            }
            if (dest == null) {
                dest = new XSSFWorkbook();
            }
            Map<String, Boolean> used = new LinkedHashMap<>();
            for (int i = 0; i < dest.getNumberOfSheets(); i++) {
                used.put(dest.getSheetName(i), Boolean.TRUE);
            }
            for (int i = 0; i < sources.size(); i++) {
                Workbook src = sources.get(i);
                if (i == passIdx) {
                    continue;
                }
                toClose.add(src);
                for (int s = 0; s < src.getNumberOfSheets(); s++) {
                    Sheet sheet = src.getSheetAt(s);
                    String name = sheet.getSheetName();
                    if (name == null || name.isBlank() || used.containsKey(name)) {
                        continue;
                    }
                    Sheet destSheet = dest.createSheet(safeSheetName(name));
                    copySheet(sheet, destSheet, dest);
                    used.put(name, Boolean.TRUE);
                }
            }
            if (dest.getNumberOfSheets() == 0) {
                dest.createSheet("Sheet1");
            }
            return dest;
        } catch (Exception ex) {
            if (dest != null) {
                try {
                    dest.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
            throw ex;
        } finally {
            for (Workbook w : toClose) {
                try {
                    w.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
        }
    }

    private static byte[] toSingleSheetWorkbook(Workbook src, Sheet srcSheet) throws Exception {
        return toSingleSheetWorkbook(src, srcSheet, srcSheet.getSheetName());
    }

    private static byte[] toSingleSheetWorkbook(Workbook src, Sheet srcSheet, String destSheetName) throws Exception {
        try (XSSFWorkbook dest = new XSSFWorkbook()) {
            Sheet destSheet = dest.createSheet(safeSheetName(destSheetName));
            copySheet(srcSheet, destSheet, dest);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                dest.write(bos);
                return bos.toByteArray();
            }
        }
    }

    private static String safeSheetName(String name) {
        String cleaned = name == null ? "Sheet" : name.replaceAll("[\\\\/?*\\[\\]:]", "_").trim();
        if (cleaned.isEmpty()) {
            cleaned = "Sheet";
        }
        return cleaned.length() <= 31 ? cleaned : cleaned.substring(0, 31);
    }

    /**
     * 在原工作簿内只留目标 Sheet 再写出，保留主题色、条件格式、页签色、绘图。
     * 会改动 {@code src}（删其它 Sheet）；调用方随后应关闭且不再读其它表。
     */
    static byte[] keepOnlySheet(Workbook src, Sheet srcSheet, String destSheetName) throws Exception {
        if (src == null || srcSheet == null) {
            throw new IllegalArgumentException("源工作簿/Sheet 不能为空");
        }
        int keepIdx = src.getSheetIndex(srcSheet);
        if (keepIdx < 0) {
            throw new IllegalStateException("未找到待保留 Sheet");
        }
        for (int i = src.getNumberOfSheets() - 1; i >= 0; i--) {
            if (i != keepIdx) {
                src.removeSheetAt(i);
                if (i < keepIdx) {
                    keepIdx--;
                }
            }
        }
        String want = safeSheetName(destSheetName);
        String current = src.getSheetName(0);
        if (!want.equals(current)) {
            // 不用 setSheetName：上传文件若含 LET/_xlpm.*，POI 改名会 FormulaParseException
            ModelProdSalesPlantSheetRenameSupport.renameSheetKeepingFormulas(src, current, want);
        }
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            src.write(bos);
            return bos.toByteArray();
        }
    }

    private static void copySheet(Sheet src, Sheet dest, Workbook destWb) {
        Map<CellStyle, CellStyle> styleMap = new HashMap<>();
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(r);
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            short lastCellNum = srcRow.getLastCellNum();
            if (lastCellNum > maxCol) {
                maxCol = lastCellNum;
            }
            for (int c = 0; c < lastCellNum; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                copyCellValue(srcCell, destCell);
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
    }

    private static void copyCellValue(Cell srcCell, Cell destCell) {
        CellType type = srcCell.getCellType();
        switch (type) {
            case STRING:
                destCell.setCellValue(srcCell.getStringCellValue());
                break;
            case NUMERIC:
                destCell.setCellValue(srcCell.getNumericCellValue());
                break;
            case BOOLEAN:
                destCell.setCellValue(srcCell.getBooleanCellValue());
                break;
            case FORMULA:
                // 公共区入库时落缓存值，避免后续匹配读不到公式结果
                try {
                    switch (srcCell.getCachedFormulaResultType()) {
                        case NUMERIC:
                            destCell.setCellValue(srcCell.getNumericCellValue());
                            break;
                        case STRING:
                            destCell.setCellValue(srcCell.getStringCellValue());
                            break;
                        case BOOLEAN:
                            destCell.setCellValue(srcCell.getBooleanCellValue());
                            break;
                        default:
                            destCell.setBlank();
                            break;
                    }
                } catch (Exception ex) {
                    try {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(destCell, ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(srcCell));
                    } catch (Exception ignored) {
                        destCell.setBlank();
                    }
                }
                break;
            case BLANK:
                destCell.setBlank();
                break;
            default:
                destCell.setBlank();
                break;
        }
    }

    /** 生成仅含表头的单 Sheet 模板工作簿 */
    public static byte[] buildHeaderOnlyWorkbook(String sheetName, String[] headers) throws Exception {
        if (sheetName == null || sheetName.isBlank()) {
            throw new IllegalArgumentException("Sheet 名不能为空");
        }
        if (headers == null || headers.length == 0) {
            throw new IllegalArgumentException("表头不能为空");
        }
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(safeSheetName(sheetName.trim()));
            Row headerRow = sheet.createRow(0);
            CellStyle headerStyle = ModelProdSalesTemplateFormats.emptyTemplateHeader(wb);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i] == null ? "" : headers[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 14 * 256);
            }
            // 公共坑位表头均为标识/文本列（含「项目号」），统一文本格式防日期误转换
            ModelProdSalesTemplateFormats.applyTextEntryArea(
                    sheet, headers.length, ModelProdSalesTemplateFormats.EMPTY_TEMPLATE_DATA_ROWS);
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
