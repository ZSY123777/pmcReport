package com.poi.modelprodsales;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 机种产销下载文件名（下载/落库展示名；上传源再下载保留原名）。
 * <ul>
 *   <li>主数据空模板：{@code 项目数据填写模板_M-d.xlsx}</li>
 *   <li>主数据生成的产销填写：{@code 产销填写_M-d.xlsx}</li>
 *   <li>直接生成区（系统写出）：{@code 产销_自动_{用户}_M-d.xlsx}</li>
 *   <li>手改区系统命名（如需显式导出）：{@code 产销_手改_{用户}_M-d.xlsx}</li>
 *   <li>系统汇总：{@code 产销最终_M-d.xlsx}</li>
 *   <li>公共坑位空模板：{@code {坑位}填写模板_M-d.xlsx}</li>
 *   <li>任意「上传源」再下载：保留原上传文件名</li>
 * </ul>
 * {@code M-d} = 月-日（如 8-6），不含时分。
 */
public final class ModelProdSalesDownloadFileNames {

    /** 月-日，例：8-6、12-31 */
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M-d");

    private ModelProdSalesDownloadFileNames() {
    }

    public static String stampMdNow() {
        return LocalDate.now().format(MD);
    }

    /** @deprecated 用 {@link #stampMdNow()} */
    @Deprecated
    public static String stampNow() {
        return stampMdNow();
    }

    /** 主数据区 · 下载空模板 */
    public static String forMasterBlankTemplate() {
        return "项目数据填写模板_" + stampMdNow() + ".xlsx";
    }

    /** 主数据上传后生成的产销填写模板（含仅表头 / 汇总版） */
    public static String forProdFillTemplate() {
        return "产销填写_" + stampMdNow() + ".xlsx";
    }

    /** @deprecated 请用 {@link #forMasterBlankTemplate()} / {@link #forProdFillTemplate()} */
    @Deprecated
    public static String forMaster() {
        return forMasterBlankTemplate();
    }

    /** 公共坑位空模板 */
    public static String forPublic(String sheetSlot) {
        String base = (sheetSlot == null || sheetSlot.isBlank())
                ? ModelProdSalesConstants.SHEET_PCS_DP_DETAIL
                : sheetSlot.trim();
        return base + "填写模板_" + stampMdNow() + ".xlsx";
    }

    /** 直接生成区（月集成 / 公式版 / 数据版） */
    public static String forAuto(String uploaderUsername) {
        return "产销_自动_" + sanitizeUploader(uploaderUsername) + "_" + stampMdNow() + ".xlsx";
    }

    /** 手改区下载 */
    public static String forHandEdit(String uploaderUsername) {
        return "产销_手改_" + sanitizeUploader(uploaderUsername) + "_" + stampMdNow() + ".xlsx";
    }

    /** 系统汇总后（带公式 / 纯数据） */
    public static String forFinal() {
        return forFinal(true);
    }

    public static String forFinal(boolean keepFormulas) {
        return "产销最终_" + (keepFormulas ? "带公式" : "纯数据") + "_" + stampMdNow() + ".xlsx";
    }

    /** 第五步确认落库名 */
    public static String forConfirmed(String uploaderUsername) {
        return "产销_确认_" + sanitizeUploader(uploaderUsername) + "_" + stampMdNow() + ".xlsx";
    }

    /** @deprecated 个人上传再下载已改为保留原名；生成结果请用 {@link #forAuto} */
    @Deprecated
    public static String forPersonal(String uploaderUsername) {
        return forAuto(uploaderUsername);
    }

    /** @deprecated 请用 {@link #forAuto} / {@link #forFinal} */
    @Deprecated
    public static String forResult() {
        return forFinal();
    }

    /**
     * 按库内分类生成下载名。
     * 公共 / 主数据 / 个人产销数据（含覆盖历史）/ 手改上传 → 保留 {@code originalFileName}。
     * 系统写出的自动表 / 汇总终表仍按规则重命名。
     */
    public static String forStoredFile(String category, String uploaderUsername,
                                       String sheetName, String originalFileName) {
        if (ModelProdSalesService.FILE_CATEGORY_PUBLIC.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_MASTER.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_PERSONAL.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_PERSONAL_HIST.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_EDITED.equals(category)) {
            return keepOriginalUploadName(originalFileName);
        }
        if (ModelProdSalesService.FILE_CATEGORY_ROLLUP.equals(category)) {
            return forFinal();
        }
        if (ModelProdSalesService.FILE_CATEGORY_CONFIRMED.equals(category)) {
            return forConfirmed(uploaderUsername);
        }
        if (ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_FORMULA.equals(category)
                || ModelProdSalesService.FILE_CATEGORY_DATA.equals(category)) {
            return forAuto(uploaderUsername);
        }
        return keepOriginalUploadName(originalFileName);
    }

    /** 兼容旧三参调用 */
    public static String forStoredFile(String category, String uploaderUsername, String sheetName) {
        return forStoredFile(category, uploaderUsername, sheetName, null);
    }

    static String keepOriginalUploadName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            return "download_" + stampMdNow() + ".xlsx";
        }
        String t = originalFileName.trim();
        // 去掉路径残留
        int slash = Math.max(t.lastIndexOf('/'), t.lastIndexOf('\\'));
        if (slash >= 0 && slash < t.length() - 1) {
            t = t.substring(slash + 1);
        }
        return t.isEmpty() ? ("download_" + stampMdNow() + ".xlsx") : t;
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
