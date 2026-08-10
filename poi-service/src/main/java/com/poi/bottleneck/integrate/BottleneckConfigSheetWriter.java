package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.springframework.stereotype.Component;

/**
 * 写入隐藏 Config Sheet：Header Cache（字段→列号）与 Week Map（输出周列→源表列号）。
 */
@Component
public class BottleneckConfigSheetWriter {

    public static final String SHEET_NAME = "_Config";
    private static final String MARKER = "BOTTLENECK_CONFIG_V1";

    public void write(BottleneckIntegrateContext ctx, BottleneckWeekColMap weekCols) {
        Workbook wb = ctx.getWorkbook();
        if (wb == null) {
            return;
        }
        Sheet sh = wb.getSheet(SHEET_NAME);
        if (sh == null) {
            sh = wb.createSheet(SHEET_NAME);
        } else {
            int last = sh.getLastRowNum();
            for (int rowIdx = 0; rowIdx <= last; rowIdx++) {
                org.apache.poi.ss.usermodel.Row row = sh.getRow(rowIdx);
                if (row == null) {
                    continue;
                }
                short lastCell = row.getLastCellNum();
                for (int c = 0; c < lastCell; c++) {
                    org.apache.poi.ss.usermodel.Cell cell = row.getCell(c);
                    if (cell != null) {
                        cell.setBlank();
                    }
                }
            }
        }
        if (sh instanceof XSSFSheet) {
            wb.setSheetHidden(wb.getSheetIndex(sh), true);
        }
        int r = 0;
        BottleneckExcelUtils.setCellString(sh, r++, 0, MARKER);
        r = writeSectionTitle(sh, r, "Header Cache（表|字段|表头行|列号）");
        r = writeHeaderRow(ctx, sh, r, "投产计划", ctx.getWsPlan(),
                entry("机种", ctx.getPlanColModel()),
                entry("制程端", ctx.getPlanColProc()),
                entry("工厂", ctx.getPlanColFactory()));
        r = writeHeaderRow(ctx, sh, r, "BOM", ctx.getWsBom(),
                entry("机种", ctx.getBomColModel()),
                entry("制程端", ctx.getBomColProc()),
                entry("BOM料号", ctx.getBomColPn()),
                entry("用量", ctx.getBomColQty()),
                entry("报废率", ctx.getBomColScrap()),
                entry("是否DO", ctx.getBomColDo()),
                entry("项目", ctx.getBomColProject()));
        r = writeHeaderRow(ctx, sh, r, "物料主数据", ctx.getWsMat(),
                entry("料号", ctx.getMatColPn()),
                entry("描述", ctx.getMatColDesc()),
                entry("版本", ctx.getMatColVer()),
                entry("制造商", ctx.getMatColSupp()),
                entry("采购", ctx.getMatColBuy()),
                entry("L/T", ctx.getMatColLt()),
                entry("MOQ", ctx.getMatColMoq()),
                entry("品类", ctx.getMatColCategory()),
                entry("装配报废率", ctx.getMatColAssemblyScrap()));
        r = writeHeaderRow(ctx, sh, r, "库存", ctx.getWsStock(),
                entry("料号", ctx.getStkColPn()),
                entry("RD库存", ctx.getStkColRdStk()),
                entry("未清", ctx.getStkColRdOpen()),
                entry("OPR", ctx.getStkColRdOpr()),
                entry("工厂", ctx.getStkColFactory()),
                entry("线边", ctx.getStkColLineSide()));
        r = writeHeaderRow(ctx, sh, r, "RD总需求", ctx.getWsRd(),
                entry("料号", ctx.getRdColPn()),
                entry("机种", ctx.getRdColModel()),
                entry("项目", ctx.getRdColProj()));
        r = writeHeaderRow(ctx, sh, r, "到料计划", ctx.getWsArrive(),
                entry("料号", ctx.getArrColPn()));
        r = writeSectionTitle(sh, r, "Week Map（输出列|周表头|投产列|到料列|RD列）");
        if (weekCols != null && weekCols.weekCount() > 0) {
            for (int i = 0; i < weekCols.weekCount(); i++) {
                int outCol = weekCols.weekStart() + i;
                String hdr = BottleneckExcelUtils.colLetter(outCol);
                BottleneckExcelUtils.setCellString(sh, r, 0, hdr);
                BottleneckExcelUtils.setCellNumeric(sh, r, 1, outCol);
                BottleneckExcelUtils.setCellNumeric(sh, r, 2, weekCols.planCol(outCol));
                BottleneckExcelUtils.setCellNumeric(sh, r, 3, weekCols.arriveCol(outCol));
                BottleneckExcelUtils.setCellNumeric(sh, r, 4, weekCols.rdCol(outCol));
                r++;
            }
        }
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("Config", "已写入隐藏表「" + SHEET_NAME + "」Header+WeekMap");
        }
    }

    private static int writeSectionTitle(Sheet sh, int r, String title) {
        BottleneckExcelUtils.setCellString(sh, r, 0, title);
        return r + 1;
    }

    private static int writeHeaderRow(BottleneckIntegrateContext ctx, Sheet sh, int r,
                                       String tableName, Sheet ws, ColEntry... entries) {
        if (ws == null) {
            return r;
        }
        int hdrRow = ctx.getSheetHeaderRow(ws);
        for (ColEntry e : entries) {
            if (e.col < 1) {
                continue;
            }
            BottleneckExcelUtils.setCellString(sh, r, 0, tableName);
            BottleneckExcelUtils.setCellString(sh, r, 1, e.label);
            BottleneckExcelUtils.setCellNumeric(sh, r, 2, hdrRow);
            BottleneckExcelUtils.setCellNumeric(sh, r, 3, e.col);
            r++;
        }
        return r;
    }

    private static ColEntry entry(String label, int col) {
        return new ColEntry(label, col);
    }

    private static final class ColEntry {
        final String label;
        final int col;

        ColEntry(String label, int col) {
            this.label = label;
            this.col = col;
        }
    }
}
