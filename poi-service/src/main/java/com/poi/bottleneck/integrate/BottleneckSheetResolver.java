package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 解析用户端与各源 Sheet（对齐 WsUser / GetWsPlan / GetWsBom 等）。
 * 仅绑定集成所需源表，忽略工作簿中其它 Sheet。
 */
public final class BottleneckSheetResolver {

    private BottleneckSheetResolver() {
    }

    public static void resolve(BottleneckIntegrateContext ctx) {
        Workbook wb = ctx.getWorkbook();
        Sheet wsUser = findUserSheet(wb);
        ctx.setWsUser(wsUser);

        ctx.setWsPlan(resolveSourceSheet(wsUser, wb, false,
                BottleneckConstants.SHEET_PLAN, "投产计划"));
        ctx.setWsBom(resolveSourceSheet(wsUser, wb, true, "BOM"));
        ctx.setWsMat(resolveSourceSheet(wsUser, wb, false, BottleneckConstants.SHEET_MAT));
        ctx.setWsStock(resolveSourceSheet(wsUser, wb, false, BottleneckConstants.SHEET_STOCK));
        ctx.setWsRd(resolveSourceSheet(wsUser, wb, true,
                BottleneckConstants.SHEET_RD, "RD"));
        ctx.setWsArrive(resolveSourceSheet(wsUser, wb, false, BottleneckConstants.SHEET_ARRIVE));
        ctx.setWsAltGroup(resolveSourceSheet(wsUser, wb, false, BottleneckConstants.SHEET_ALT_GROUP));
    }

    /**
     * 对齐 VBA {@code ValidateIntegrateLocalRequiredSheets}：仅用户端、投产计划、BOM 为必需。
     */
    public static void validateForIntegrate(BottleneckIntegrateContext ctx) {
        List<String> missing = new ArrayList<>();
        if (ctx.getWsUser() == null) {
            missing.add("用户端模板(Z1=USER_CLIENT_TEMPLATE_V2 或表名「用户端模板」)");
        } else if (!layoutEmbedAtBa(ctx)) {
            missing.add("用户端内嵌版式(BA列区第130行起，服务端将自动注入内置模板)");
        }
        if (ctx.getWsPlan() == null) {
            missing.add(BottleneckConstants.SHEET_PLAN);
        }
        if (ctx.getWsBom() == null) {
            missing.add("BOM表");
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("集成缺少必需 Sheet：" + String.join("、", missing));
        }
    }

    public static boolean layoutEmbedAtBa(BottleneckIntegrateContext ctx) {
        Sheet ws = ctx.getWsUser();
        if (ws == null) {
            return false;
        }
        String item = BottleneckExcelUtils.cellString(ws,
                BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_DATA_START) - 1,
                BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_ITEM) - 1);
        return !item.isEmpty();
    }

    private static Sheet resolveSourceSheet(Sheet wsUser, Workbook wb, boolean likeMatch, String... keys) {
        Sheet fromList = findListedSourceSheet(wsUser, wb, keys);
        if (fromList != null) {
            return fromList;
        }
        for (String key : keys) {
            Sheet exact = findSheetExact(wb, key);
            if (isUsableSourceSheet(exact)) {
                return exact;
            }
        }
        if (likeMatch) {
            for (String key : keys) {
                Sheet like = findSheetLikeUsable(wb, key);
                if (like != null) {
                    return like;
                }
            }
            return null;
        }
        for (String key : keys) {
            Sheet like = findSheetLikeUsable(wb, key);
            if (like != null) {
                return like;
            }
        }
        return null;
    }

    /**
     * 用户端 G 列表（D 列 Sheet 名）：仅当名称在工作簿中真实存在时才采用。
     */
    private static Sheet findListedSourceSheet(Sheet wsUser, Workbook wb, String... keys) {
        if (wsUser == null || keys == null || keys.length == 0) {
            return null;
        }
        for (int r = BottleneckConstants.UI_LIST_START_ROW; r <= BottleneckConstants.UI_LIST_MAX_ROW; r++) {
            String listedName = BottleneckExcelUtils.cellString(wsUser, r - 1,
                    BottleneckConstants.UI_COL_NAME - 1);
            if (listedName.isEmpty()) {
                continue;
            }
            Sheet ws = wb.getSheet(listedName);
            if (!isUsableSourceSheet(ws)) {
                continue;
            }
            if (matchesSourceKey(listedName, keys)) {
                return ws;
            }
        }
        return null;
    }

    private static boolean matchesSourceKey(String sheetName, String... keys) {
        String nameUp = sheetName.toUpperCase(Locale.ROOT);
        for (String key : keys) {
            if (key == null || key.isEmpty()) {
                continue;
            }
            String keyUp = key.toUpperCase(Locale.ROOT);
            if (nameUp.equals(keyUp) || nameUp.contains(keyUp)) {
                return true;
            }
        }
        return false;
    }

    private static Sheet findUserSheet(Workbook wb) {
        if (wb == null) {
            return null;
        }
        Sheet byName = wb.getSheet(BottleneckConstants.USER_SHEET_NAME);
        if (isUserClientSheet(byName)) {
            return byName;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet ws = wb.getSheetAt(i);
            if (BottleneckConstants.USER_SHEET_NAME.equals(ws.getSheetName())
                    && isUserClientSheet(ws)) {
                return ws;
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet ws = wb.getSheetAt(i);
            if (isUserClientSheet(ws)) {
                return ws;
            }
        }
        return null;
    }

    public static Sheet findSheetExact(Workbook wb, String name) {
        if (wb == null || name == null || name.isEmpty()) {
            return null;
        }
        return wb.getSheet(name);
    }

    private static Sheet findSheetLikeUsable(Workbook wb, String part) {
        if (wb == null || part == null || part.isEmpty()) {
            return null;
        }
        String want = part.toUpperCase(Locale.ROOT);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet ws = wb.getSheetAt(i);
            if (!isUsableSourceSheet(ws)) {
                continue;
            }
            if (ws.getSheetName().toUpperCase(Locale.ROOT).contains(want)) {
                return ws;
            }
        }
        return null;
    }

    /** 集成源表：排除用户端、缓存、历史输出等无关 Sheet */
    public static boolean isOutputSheet(Sheet ws) {
        if (ws == null) {
            return false;
        }
        String marker = BottleneckExcelUtils.cellString(ws, 0, BottleneckConstants.COL_OUTPUT_MAX - 1);
        if (BottleneckConstants.OUTPUT_SHEET_MARKER.equals(marker)) {
            return true;
        }
        String z1 = BottleneckExcelUtils.cellString(ws, 0, 25);
        return BottleneckConstants.OUTPUT_SHEET_MARKER.equals(z1);
    }

    /**
     * 删除与本次待集成机种同名的陈旧输出 Sheet（含 _1/_2、（2）/（3）后缀），
     * 避免重复集成或 BOM/计划机种写法略异时叠出多张同机型表。
     */
    public static int removeStaleModelOutputSheets(Workbook wb, BottleneckIntegrateContext ctx,
                                                    List<String> planModels) {
        if (wb == null || planModels == null || planModels.isEmpty()) {
            return 0;
        }
        int removed = 0;
        Set<String> baseNames = new HashSet<>();
        for (String model : planModels) {
            baseNames.add(BottleneckExcelUtils.sanitizeSheetName(model).toUpperCase(Locale.ROOT));
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            Sheet ws = wb.getSheetAt(i);
            if (isKnownSourceSheet(ctx, ws)) {
                continue;
            }
            String name = ws.getSheetName();
            if (name == null || name.isEmpty()) {
                continue;
            }
            if (matchesStaleModelOutputName(name, baseNames)) {
                wb.removeSheetAt(i);
                removed++;
            }
        }
        return removed;
    }

    private static boolean matchesStaleModelOutputName(String sheetName, Set<String> baseNames) {
        String up = sheetName.toUpperCase(Locale.ROOT);
        if (baseNames.contains(up)) {
            return true;
        }
        for (String base : baseNames) {
            if (up.length() <= base.length() || !up.startsWith(base)) {
                continue;
            }
            String suffix = sheetName.substring(base.length());
            // 历史：Model_1 / Model_2
            if (suffix.length() > 1 && suffix.charAt(0) == '_') {
                String digits = suffix.substring(1);
                if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit)) {
                    return true;
                }
            }
            // 现规则：Model（2）/ Model（3）…（全角括号）
            if (suffix.length() >= 3 && suffix.charAt(0) == '（' && suffix.charAt(suffix.length() - 1) == '）') {
                String digits = suffix.substring(1, suffix.length() - 1);
                if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit)) {
                    return true;
                }
            }
            // 半角：Model (2)
            if (suffix.matches(" \\(\\d+\\)")) {
                return true;
            }
        }
        return false;
    }

    /** 集成前删除历史输出 Sheet（仅带 BOTTLENECK_OUT_V1 标记，且非源数据表） */
    public static int removePriorOutputSheets(Workbook wb, BottleneckIntegrateContext ctx) {
        if (wb == null) {
            return 0;
        }
        int removed = 0;
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            Sheet ws = wb.getSheetAt(i);
            if (isKnownSourceSheet(ctx, ws)) {
                continue;
            }
            if (isOutputSheet(ws)) {
                wb.removeSheetAt(i);
                removed++;
            }
        }
        return removed;
    }

    /** 投产计划 / BOM 等源数据表，集成过程不得删除或覆写 */
    public static boolean isKnownSourceSheet(BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null || ctx == null) {
            return false;
        }
        if (ws == ctx.getWsUser() || ws == ctx.getWsPlan() || ws == ctx.getWsBom()) {
            return true;
        }
        if (ws == ctx.getWsMat() || ws == ctx.getWsStock() || ws == ctx.getWsRd()) {
            return true;
        }
        if (ws == ctx.getWsArrive() || ws == ctx.getWsAltGroup()) {
            return true;
        }
        String logMarker = BottleneckExcelUtils.cellString(ws, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1);
        if (BottleneckConstants.OP_LOG_SHEET_MARKER.equals(logMarker)) {
            return true;
        }
        String name = ws.getSheetName();
        if (name == null) {
            return false;
        }
        String up = name.toUpperCase(Locale.ROOT);
        return up.contains("投产计划") || up.contains("BOM") || up.contains("物料")
                || up.contains("库存") || up.contains("到料");
    }

    /**
     * 落盘前移除集成过程内部表：操作日志、用户端模板（含 Z1 标记表）。
     * 集成时仍可使用二者读取版式/写诊断，但不写入下载结果。
     */
    public static void removeInternalSheets(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            if (isInternalSheet(wb.getSheetAt(i))) {
                wb.removeSheetAt(i);
            }
        }
    }

    public static boolean isInternalSheet(Sheet ws) {
        if (ws == null) {
            return false;
        }
        String name = ws.getSheetName();
        if (BottleneckConstants.OP_LOG_SHEET_NAME.equals(name)
                || BottleneckConstants.USER_SHEET_NAME.equals(name)
                || "_CacheStk".equals(name)
                || "_CacheBomDo".equals(name)
                || "_CacheArr".equals(name)
                || "_CacheRdOth".equals(name)
                || "_Config".equals(name)) {
            return true;
        }
        String logMarker = BottleneckExcelUtils.cellString(ws, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1);
        if (BottleneckConstants.OP_LOG_SHEET_MARKER.equals(logMarker)) {
            return true;
        }
        return isUserClientSheet(ws);
    }

    private static boolean isUsableSourceSheet(Sheet ws) {
        if (ws == null) {
            return false;
        }
        if (isUserClientSheet(ws) || isUserCacheSheet(ws) || isOutputSheet(ws)) {
            return false;
        }
        return true;
    }

    private static boolean isUserClientSheet(Sheet ws) {
        return BottleneckConstants.USER_CLIENT_MARKER.equals(
                BottleneckExcelUtils.cellString(ws, 0, 25));
    }

    private static boolean isUserCacheSheet(Sheet ws) {
        return BottleneckConstants.USER_CACHE_MARKER.equals(
                BottleneckExcelUtils.cellString(ws, 0, 25));
    }
}
