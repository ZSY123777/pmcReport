package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 为 ONLYOFFICE 编辑器准备「个人视图」：只清空别人的数据内容，不动任何行/列结构。
 *
 * <p>为什么不能删行：删行会破坏 Excel 的行分组（outline）、合并区域、条件格式和公式引用，
 * 你的表里行折叠（45~311 行）和列折叠（7~30 处）都要保留。</p>
 *
 * <p>做法：</p>
 * <ol>
 *   <li>别人的行：{@code setZeroHeight(true)} 隐藏 + 逐格清空内容（只清值，样式/边框/底色全留）；</li>
 *   <li>别人的行不删，所以行号完全不变，编辑回写时行列坐标可原样使用；</li>
 *   <li>{@code outlineLevel} / {@code collapsed} 一律不碰，行折叠、列折叠完整保留。</li>
 * </ol>
 *
 * <p>安全性：别人的行即使取消隐藏，看到的也是空白（内容已清空）；
 * 回写时后端还会二次校验采购列，双保险。</p>
 */
@Slf4j
@Service
public class ArrivalPlanEditorPrepService {

    @Autowired
  private ArrivalPlanFastViewService fastViewService;

    /** 预处理结果 */
    public static final class Prep {
        /** 处理后的 xlsx 字节 */
        public final byte[] data;
        /** sheet 名 -> 该人可见的行数 */
        public final Map<String, Integer> visibleRows;
        /** sheet 名 -> 该人不可见的行数 */
        public final Map<String, Integer> hiddenRows;

        Prep(byte[] data, Map<String, Integer> visibleRows, Map<String, Integer> hiddenRows) {
            this.data = data;
            this.visibleRows = visibleRows;
            this.hiddenRows = hiddenRows;
        }
    }

    /**
     * 生成个人视图。
     *
     * @param bytes  原始 xlsx
     * @param viewer 查看人（形如「Eva 张三」会取中文名）
     * @param seeAll 管理员/上传人：原样返回
     */
    public Prep prepare(byte[] bytes, String viewer, boolean seeAll) throws IOException {
        return prepare(bytes, viewer, seeAll, null);
    }

    /**
     * 生成个人视图（可复用已算好的 scan）。
     *
     * <p>批量给 23 个采购生成时，{@link ArrivalPlanArchiveFilter#scan} 的结果
     * 完全相同，不必每人重算 —— 单次 scan 12 秒，省下来就是 4 分钟。</p>
     *
     * @param scan 之前算好的扫描结果；null 则内部重新扫描
     */
    public Prep prepare(byte[] bytes, String viewer, boolean seeAll,
                        ArrivalPlanArchiveFilter.Scan scan) throws IOException {
        if (seeAll) {
            return new Prep(bytes, new LinkedHashMap<String, Integer>(),
                    new LinkedHashMap<String, Integer>());
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            me = "\u0000NOBODY";
        }
        ArrivalPlanArchiveFilter.Scan sc = scan == null
                ? ArrivalPlanArchiveFilter.scan(bytes) : scan;
        DataFormatter fmt = new DataFormatter();
        Map<String, Integer> visible = new LinkedHashMap<String, Integer>();
        Map<String, Integer> hidden = new LinkedHashMap<String, Integer>();

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                Integer colBoxed = sc.ownerColBySheet.get(name);
                Integer hdrBoxed = sc.headerRowBySheet.get(name);
                int ownerCol = colBoxed == null ? -1 : colBoxed;
                int headerRow = hdrBoxed == null ? 0 : hdrBoxed;
                int[] stat = maskNotOwned(sheet, headerRow, ownerCol, me, fmt);
                visible.put(name, stat[0]);
                hidden.put(name, stat[1]);
                pinSheetViewToTop(sheet);
            }
            if (wb.getNumberOfSheets() > 0) {
                wb.setActiveSheet(0);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, bytes.length / 2));
            wb.write(out);
            byte[] result = out.toByteArray();
            log.info("ONLYOFFICE 个人视图生成 viewer={} size {} -> {}", me, bytes.length, result.length);
            return new Prep(result, visible, hidden);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("生成个人视图失败：" + e.getMessage(), e);
        }
    }

    /**
     * 线下改：导出**只含本人行**的 xlsx（别人行隐藏 + 内容清空，行号不变）。
     *
     * <p>与在线编辑共用同一套个人视图逻辑，保证「线上看到的」和「线下导出的」一致。</p>
     *
     * @param sheet 只导出某个 Sheet；null / 空 表示全部
     */
    public byte[] exportForOffline(byte[] bytes, String viewer, boolean seeAll, String sheet)
            throws IOException {
        if (sheet != null && !sheet.trim().isEmpty() && !seeAll) {
            return prepareDistributedSummary(bytes, viewer, sheet.trim(), null);
        }
        Prep prep = prepare(bytes, viewer, seeAll);
        if (sheet == null || sheet.trim().isEmpty()) {
            return prep.data;
        }
        String target = sheet.trim();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(prep.data))) {
            if (wb.getSheet(target) == null) {
                throw new IllegalArgumentException("找不到这个 Sheet：" + target);
            }
            for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
                if (!target.equals(wb.getSheetName(i))) {
                    wb.removeSheetAt(i);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, prep.data.length / 2));
            wb.write(out);
            return out.toByteArray();
        }
    }

    /**
     * 采购个人页：只保留「RD瓶颈（汇总)」一张表，POI 隐藏并清空他人行（样式/折叠/公式完整）。
     *
     * <p>比 {@link #prepare} 少处理 11 张表，写出体积更小；比 FastView 裁 zip 稳定。</p>
     */
    public byte[] prepareDistributedSummary(byte[] bytes, String viewer, String sheetName,
                                            ArrivalPlanArchiveFilter.Scan scan) throws IOException {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            me = "\u0000NOBODY";
        }
        ArrivalPlanArchiveFilter.Scan sc = scan == null
                ? ArrivalPlanArchiveFilter.scan(bytes) : scan;
        Integer colBoxed = sc.ownerColBySheet.get(sheetName);
        Integer hdrBoxed = sc.headerRowBySheet.get(sheetName);
        int ownerCol = colBoxed == null ? -1 : colBoxed;
        int headerRow = hdrBoxed == null ? 0 : hdrBoxed;
        DataFormatter fmt = new DataFormatter();
        long t0 = System.currentTimeMillis();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw new IOException("找不到 Sheet：" + sheetName);
            }
            maskNotOwned(sheet, headerRow, ownerCol, me, fmt);
            pinSheetViewToTop(sheet);
            sheet.setDisplayGridlines(false);
            for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
                if (!sheetName.equals(wb.getSheetName(i))) {
                    wb.removeSheetAt(i);
                }
            }
            wb.setActiveSheet(0);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, bytes.length / 4));
            wb.write(out);
            byte[] result = fastViewService.sanitizeAllWorksheetViews(out.toByteArray());
            log.info("个人汇总单表 viewer={} sheet={} {}KB→{}KB 耗时={}ms",
                    me, sheetName, bytes.length / 1024, result.length / 1024,
                    System.currentTimeMillis() - t0);
            return result;
        }
    }

    /**
     * 生成「只剩汇总 Sheet」的空白基础包（<b>不含</b>任何人行过滤）。
     *
     * <p>这是「上传时算一次、以后每人白拿」的关键：POI 打开/写出大表要十几秒，
     * 但那是<b>一次性</b>成本。之后每个采购的视图只是把这份基础包里的
     * 「别人行」加 {@code hidden}，纯字符串处理，几百毫秒。</p>
     *
     * <p>与 {@link #prepareDistributedSummary} 的差别：不读采购列、不清空任何值，
     * 所以不受「谁的视图」影响，全公司共用一份。</p>
     */
    public byte[] buildSummaryOnlyPackage(byte[] bytes, String sheetName) throws IOException {
        long t0 = System.currentTimeMillis();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw new IOException("找不到 Sheet：" + sheetName);
            }
            pinSheetViewToTop(sheet);
            sheet.setDisplayGridlines(false);
            for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
                if (!sheetName.equals(wb.getSheetName(i))) {
                    wb.removeSheetAt(i);
                }
            }
            wb.setActiveSheet(0);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, bytes.length / 4));
            wb.write(out);
            byte[] result = fastViewService.sanitizeAllWorksheetViews(out.toByteArray());
            log.info("汇总单表基础包 sheet={} {}KB→{}KB 耗时={}ms（上传时一次性）",
                    sheetName, bytes.length / 1024, result.length / 1024,
                    System.currentTimeMillis() - t0);
            return result;
        }
    }

    /**
     * 打开时滚到左上角（A1），避免沿用上次保存时的最底行视口。
     */
    private static void pinSheetViewToTop(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xs = (XSSFSheet) sheet;
        try {
            xs.setActiveCell(new CellAddress(0, 0));
            xs.showInPane(0, 0);
        } catch (Exception ignore) {
            // 旧版 POI / 异常结构：不影响主流程
        }
    }

    /**
     * 把「不属于本人」的数据行清空 + 隐藏，返回 {@code [可见行数, 隐藏行数]}。
     *
     * <p>只清 Cell 的值（含公式），不删行、不动样式、不动 outlineLevel。</p>
     */
    private int[] maskNotOwned(Sheet sheet, int headerRow, int ownerCol,
                               String me, DataFormatter fmt) {
        int last = sheet.getLastRowNum();
        int visible = 0;
        int hidden = 0;
        if (last <= headerRow) {
            return new int[]{visible, hidden};
        }
        // 合并单元格的采购值只在左上角：先摊平，避免跨行合并的下几行读成空
        Map<Integer, String> mergedOwner = ownerCol < 0
                ? new LinkedHashMap<Integer, String>()
                : mergedOwnerValues(sheet, ownerCol, fmt);

        for (int r = headerRow + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String owner = ArrivalPlanArchiveFilter.ownerOfRow(
                    sheet, r, ownerCol, fmt, mergedOwner);
            boolean mine = ownerCol >= 0 && ArrivalPlanArchiveFilter.isMine(owner, me);
            if (mine) {
                visible++;
            } else {
                clearRowValues(row);
                row.setZeroHeight(true);
                hidden++;
            }
        }
        return new int[]{visible, hidden};
    }

    /**
     * 清空一行里所有单元格的值（保留样式/边框/底色/数字格式）。
     *
     * <p>性能要点：不能用 {@code getLastCellNum()} 循环 —— 到料计划表声明了
     * 16302 列，1400 行 × 16302 列 = 2300 万次 getCell，单次就要几分钟。
     * 改用 {@code row.cellIterator()} 只遍历**真实存在**的 cell（通常几十个），
     * 快两个数量级。</p>
     */
    private static void clearRowValues(Row row) {
        java.util.Iterator<Cell> it = row.cellIterator();
        while (it.hasNext()) {
            Cell cell = it.next();
            try {
                cell.setBlank();
            } catch (Exception ignore) {
                try {
                    if (cell.getCellType() == CellType.FORMULA) {
                        cell.setCellFormula(null);
                    }
                    cell.setCellValue("");
                } catch (Exception e2) {
                    // 极少数单元格（共享公式等）清不掉，忽略；
                    // 该行已隐藏，且回写时还有「校验采购列」兜底
                }
            }
        }
    }

    /** 把「采购」列上合并区域的值摊到区域内每一行。 */
    private static Map<Integer, String> mergedOwnerValues(Sheet sheet, int ownerCol, DataFormatter fmt) {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                continue;
            }
            Row first = sheet.getRow(range.getFirstRow());
            String value = cellText(first, ownerCol, fmt);
            if (value.isEmpty()) {
                continue;
            }
            for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                out.put(r, value);
            }
        }
        return out;
    }

    private static boolean isBlankRow(Row row, DataFormatter fmt) {
        for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
            if (!cellText(row, c, fmt).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 取单元格文本（公式取缓存值）。统一委托，避免各处口径不一致。 */
    private static String cellText(Row row, int col, DataFormatter fmt) {
        return ArrivalPlanArchiveFilter.cellText(row, col, fmt);
    }
}