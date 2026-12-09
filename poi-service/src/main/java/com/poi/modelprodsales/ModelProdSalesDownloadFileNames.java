package com.poi.modelprodsales;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * 机种产销下载/落库文件名。
 * <ul>
 *   <li>空模板：{@code 空模板.xlsx}</li>
 *   <li>产销填写：{@code 产销填写_{M月}.xlsx}</li>
 *   <li>填写宏模板：{@code 产销填写_{M月}_宏.xlsm}（仅填写副本宏，不含排序/汇总宏）</li>
 *   <li>公式版 / 数据版（含生成下月、确认）：{@code 产销_公式_{M月}.xlsx} / {@code 产销_数据_{M月}.xlsx}</li>
 *   <li>系统汇总：{@code 产销汇总_{M月}.xlsx}</li>
 *   <li>上传源再下载：保留原上传文件名</li>
 * </ul>
 * 「月份」= 该表所属自然月（如 11月），不含年份。
 */
public final class ModelProdSalesDownloadFileNames {

    private static final DateTimeFormatter PERIOD_KEY = DateTimeFormatter.ofPattern("yyyy-MM");
    /** 兼容旧 stampMdNow 调用 */
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M-d");

    private ModelProdSalesDownloadFileNames() {
    }

    /** 月份段：11月（不含年） */
    public static String periodStamp(YearMonth ym) {
        YearMonth m = ym != null ? ym : YearMonth.now();
        return m.getMonthValue() + "月";
    }

    /** 从库内 sheet_name（多为 yyyy-MM）解析月版本 */
    public static YearMonth periodFromSheetName(String sheetName) {
        if (sheetName == null || sheetName.isBlank()) {
            return YearMonth.now();
        }
        String t = sheetName.trim();
        // 覆盖历史：2026-07|c:1
        int pipe = t.indexOf('|');
        if (pipe > 0) {
            t = t.substring(0, pipe).trim();
        }
        try {
            return YearMonth.parse(t, PERIOD_KEY);
        } catch (DateTimeParseException e) {
            String norm = t.replace('/', '-');
            String[] parts = norm.split("-");
            if (parts.length >= 2) {
                try {
                    return YearMonth.of(Integer.parseInt(parts[0].trim()),
                            Integer.parseInt(parts[1].trim()));
                } catch (Exception ignore) {
                    // fall through
                }
            }
            return YearMonth.now();
        }
    }

    /** @deprecated 新命名不再用月-日戳；保留以免外部调用编译失败 */
    @Deprecated
    public static String stampMdNow() {
        return LocalDate.now().format(MD);
    }

    /** @deprecated 用 {@link #stampMdNow()} */
    @Deprecated
    public static String stampNow() {
        return stampMdNow();
    }

    /** 第一步 · 空模板（无项目信息） */
    public static String forMasterBlankTemplate() {
        return "空模板.xlsx";
    }

    /** 上传项目信息后生成的产销填写模板 */
    public static String forProdFillTemplate(YearMonth period) {
        return "产销填写_" + periodStamp(period) + ".xlsx";
    }

    /** 填写副本：宏填写的产销模板 */
    public static String forFillMacroTemplate(YearMonth period) {
        return "产销填写_" + periodStamp(period) + "_宏.xlsm";
    }

    /** @deprecated 请传月版本 {@link #forProdFillTemplate(YearMonth)} */
    @Deprecated
    public static String forProdFillTemplate() {
        return forProdFillTemplate(YearMonth.now());
    }

    /** @deprecated 请用 {@link #forMasterBlankTemplate()} / {@link #forProdFillTemplate(YearMonth)} */
    @Deprecated
    public static String forMaster() {
        return forMasterBlankTemplate();
    }

    /** 公共坑位空模板 */
    public static String forPublic(String sheetSlot) {
        String base = (sheetSlot == null || sheetSlot.isBlank())
                ? ModelProdSalesConstants.SHEET_PCS_DP_DETAIL
                : sheetSlot.trim();
        return base + "填写模板.xlsx";
    }

    /** 第三/四/五步 · 公式版（含生成下月） */
    public static String forFormula(YearMonth period) {
        return "产销_公式_" + periodStamp(period) + ".xlsx";
    }

    /** 第三步 · 投产-DP测试A（整厂 0/1 跨） */
    public static String forFormulaDpTest(YearMonth period) {
        return "产销_公式_DP测试A_" + periodStamp(period) + ".xlsx";
    }

    /** 第三步 · 投产-DP测试B（两段式 × 光%） */
    public static String forFormulaDpTestB(YearMonth period) {
        return "产销_公式_DP测试B_" + periodStamp(period) + ".xlsx";
    }

    /** 第三步 · 投产-DP测试C（两段式，剩余整落销售预测厂） */
    public static String forFormulaDpTestC(YearMonth period) {
        return "产销_公式_DP测试C_" + periodStamp(period) + ".xlsx";
    }

    /** 旧文件名。页面公式版已改用 {@link #forFormula}。 */
    public static String forFormulaDpTestWeek(YearMonth period) {
        return "产销_公式_DP落点周测试_" + periodStamp(period) + ".xlsx";
    }

    /** 第三/四/五步 · 数据版（含生成下月） */
    public static String forData(YearMonth period) {
        return "产销_数据_" + periodStamp(period) + ".xlsx";
    }

    /** 按分类选公式/数据名 */
    public static String forFormulaOrData(YearMonth period, boolean formulaMode) {
        return formulaMode ? forFormula(period) : forData(period);
    }

    /** 第六步 · 系统汇总 */
    public static String forRollup(YearMonth period) {
        return "产销汇总_" + periodStamp(period) + ".xlsx";
    }

    /** 月集成落库名 */
    public static String forBundle(YearMonth period) {
        return "月集成_" + periodStamp(period) + ".xlsx";
    }

    /** @deprecated 请用 {@link #forFormula(YearMonth)} / {@link #forData(YearMonth)} */
    @Deprecated
    public static String forAuto(String uploaderUsername) {
        return forFormula(YearMonth.now());
    }

    /** @deprecated 手改上传保留原名 */
    @Deprecated
    public static String forHandEdit(String uploaderUsername) {
        return "产销_手改_" + sanitizeUploader(uploaderUsername) + ".xlsx";
    }

    /** @deprecated 请用 {@link #forRollup(YearMonth)} */
    @Deprecated
    public static String forFinal() {
        return forRollup(YearMonth.now());
    }

    /** @deprecated 请用 {@link #forRollup(YearMonth)} */
    @Deprecated
    public static String forFinal(boolean keepFormulas) {
        return forRollup(YearMonth.now());
    }

    /** @deprecated 确认落库与四步同名，请用 {@link #forFormulaOrData} */
    @Deprecated
    public static String forConfirmed(String uploaderUsername) {
        return forFormula(YearMonth.now());
    }

    /** @deprecated */
    @Deprecated
    public static String forPersonal(String uploaderUsername) {
        return forFormula(YearMonth.now());
    }

    /** @deprecated */
    @Deprecated
    public static String forResult() {
        return forRollup(YearMonth.now());
    }

    /**
     * 按库内分类生成下载名。
     * 公共 / 主数据 / 个人产销数据（含覆盖历史）/ 手改上传 → 保留 {@code originalFileName}。
     * 系统写出的自动表 / 汇总终表按月版本重命名。
     */
    public static String forStoredFile(String category, String uploaderUsername,
                                       String sheetName, String originalFileName) {
        YearMonth period = periodFromSheetName(sheetName);
        if (ModelProdSalesService.FILE_CATEGORY_PUBLIC.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_MASTER.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_PERSONAL.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_PERSONAL_HIST.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_EDITED.equals(category)) {
            return keepOriginalUploadName(originalFileName);
        }
        if (ModelProdSalesService.FILE_CATEGORY_ROLLUP.equals(category)) {
            return withStoredExtension(forRollup(period), originalFileName);
        }
        if (ModelProdSalesService.FILE_CATEGORY_CONFIRMED.equals(category)) {
            // 确认表与四步同名：优先沿用已落库名（已是 产销_公式/数据_月）
            if (originalFileName != null
                    && (originalFileName.contains("产销_公式_") || originalFileName.contains("产销_数据_"))) {
                return keepOriginalUploadName(originalFileName);
            }
            return withStoredExtension(forFormula(period), originalFileName);
        }
        if (ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE.equals(category)) {
            return forBundle(period);
        }
        if (ModelProdSalesService.FILE_CATEGORY_FORMULA.equals(category)) {
            return forFormula(period);
        }
        if (ModelProdSalesService.FILE_CATEGORY_DATA.equals(category)) {
            return forData(period);
        }
        return keepOriginalUploadName(originalFileName);
    }

    /** 兼容旧三参调用 */
    public static String forStoredFile(String category, String uploaderUsername, String sheetName) {
        return forStoredFile(category, uploaderUsername, sheetName, null);
    }

    /** 库里已是带宏的 xlsm 时，下载名也用 xlsm。旧的 xlsx 仍按 xlsx 下载。 */
    static String withStoredExtension(String standardName, String originalFileName) {
        if (originalFileName != null && originalFileName.toLowerCase(Locale.ROOT).endsWith(".xlsm")) {
            return ModelProdSalesRefreshMacroInject.xlsmName(standardName);
        }
        return standardName;
    }

    /**
     * 按文件内容决定扩展名。带宏的工作簿用 xlsm，没有宏却叫 xlsm 的改回 xlsx。
     * 页面上每一类下载都走这里。
     */
    public static String alignToWorkbook(String fileName, byte[] data) {
        String name = fileName == null || fileName.isBlank() ? "download.xlsx" : fileName.trim();
        if (hasVbaProject(data)) {
            return ModelProdSalesRefreshMacroInject.xlsmName(name);
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(".xlsm")) {
            int dot = name.lastIndexOf('.');
            return name.substring(0, dot) + ".xlsx";
        }
        return name;
    }

    public static boolean hasVbaProject(byte[] data) {
        if (data == null || data.length < 16 || data[0] != 'P' || data[1] != 'K') {
            return false;
        }
        byte[] needle = "vbaProject.bin".getBytes(StandardCharsets.US_ASCII);
        int last = data.length - needle.length;
        for (int i = 0; i <= last; i++) {
            boolean hit = true;
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    hit = false;
                    break;
                }
            }
            if (hit) {
                return true;
            }
        }
        return false;
    }

    static String keepOriginalUploadName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return "download.xlsx";
        }
        String t = originalFileName.trim();
        int slash = Math.max(t.lastIndexOf('/'), t.lastIndexOf('\\'));
        if (slash >= 0 && slash < t.length() - 1) {
            t = t.substring(slash + 1);
        }
        return t.isEmpty() ? "download.xlsx" : t;
    }

    static String sanitizeUploader(String uploader) {
        if (uploader == null || uploader.isBlank()) {
            return "未知";
        }
        String t = uploader.trim()
                .replace('\\', '_')
                .replace('/', '_')
                .replace(':', '_')
                .replace('*', '_')
                .replace('?', '_')
                .replace('"', '_')
                .replace('<', '_')
                .replace('>', '_')
                .replace('|', '_')
                .replace(' ', '_');
        return t.isEmpty() ? "未知" : t;
    }
}
