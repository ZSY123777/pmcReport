package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * 当工作簿缺少「用户端模板」或未烘焙 BA 内嵌版式时，由服务端自动注入标准模板。
 */
public final class BottleneckBundledUserTemplate {

    private BottleneckBundledUserTemplate() {
    }

    /**
     * 在 {@link BottleneckSheetResolver#resolve} 之后、{@link BottleneckLayoutEmbedEnsurer#ensureReady} 之前调用。
     *
     * @return 是否新建或补写了用户端模板
     */
    public static boolean provisionIfMissing(BottleneckIntegrateContext ctx) {
        if (ctx == null || ctx.getWorkbook() == null) {
            return false;
        }
        Workbook wb = ctx.getWorkbook();
        Sheet wsUser = ctx.getWsUser();
        boolean created = false;
        if (wsUser == null) {
            wsUser = wb.getSheet(BottleneckConstants.USER_SHEET_NAME);
            if (wsUser == null) {
                wsUser = wb.createSheet(BottleneckConstants.USER_SHEET_NAME);
                created = true;
            }
            ctx.setWsUser(wsUser);
        }
        if (!BottleneckConstants.USER_CLIENT_MARKER.equals(
                BottleneckExcelUtils.cellString(wsUser, 0, 25))) {
            BottleneckExcelUtils.setCellString(wsUser, 0, 25, BottleneckConstants.USER_CLIENT_MARKER);
            created = true;
        }
        if (!BottleneckSheetResolver.layoutEmbedAtBa(ctx)) {
            if (!installBundledEmbed(wsUser, wb)) {
                BottleneckBundledLayout.installEmbed(wsUser);
            }
            ctx.setLayoutColLead(BottleneckLayoutEmbedEnsurer.detectLayoutEmbedLeadCol(ctx));
            created = true;
        }
        if (created && ctx.getOpLog() != null) {
            ctx.getOpLog().step("用户端", "已注入服务端内置 xlsx 版式（无用户端 Sheet 或未烘焙版式时自动补齐）");
        }
        return created;
    }

    static boolean installBundledEmbedIfPossible(Sheet wsUser, Workbook wb) {
        try {
            if (BottleneckBundledTemplateResource.installEmbed(wsUser, wb)) {
                return true;
            }
        } catch (Exception ignored) {
            // classpath 无 xlsx 时走工厂内存版
        }
        try (Workbook built = BottleneckBundledTemplateFactory.create()) {
            Sheet src = built.getSheet(BottleneckConstants.USER_SHEET_NAME);
            if (src == null) {
                return false;
            }
            BottleneckBundledTemplateResource.copyEmbedFromBundledSheet(src, wsUser, wb);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean installBundledEmbed(Sheet wsUser, Workbook wb) {
        return installBundledEmbedIfPossible(wsUser, wb);
    }
}
