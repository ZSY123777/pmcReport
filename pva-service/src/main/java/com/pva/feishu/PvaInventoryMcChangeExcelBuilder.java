package com.pva.feishu;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 库存 MC 变更飞书附件：一行一条变更明细。 */
public final class PvaInventoryMcChangeExcelBuilder {

    private static final String[] HEADERS = {
            "物料号", "项目号", "项目名称", "原MC", "新MC", "PC", "提交人"
    };

    private PvaInventoryMcChangeExcelBuilder() {
    }

    public static byte[] buildXlsx(List<PvaInventoryProjectNotifyService.McTransferItem> items, String submitter) {
        if (items == null || items.isEmpty()) {
            return new byte[0];
        }
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("库存项目变更");
            Row header = sheet.createRow(0);
            for (int c = 0; c < HEADERS.length; c++) {
                header.createCell(c).setCellValue(HEADERS[c]);
            }
            int rowIdx = 1;
            String defaultSubmitter = blankToDash(submitter);
            for (PvaInventoryProjectNotifyService.McTransferItem item : items) {
                if (item == null) {
                    continue;
                }
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(blankToDash(item.materialNo));
                row.createCell(1).setCellValue(blankToDash(item.projectNo));
                row.createCell(2).setCellValue(blankToDash(item.projectName));
                row.createCell(3).setCellValue(blankToDash(item.oldMc));
                row.createCell(4).setCellValue(blankToDash(item.newMc));
                row.createCell(5).setCellValue(blankToDash(item.pc));
                String who = isBlank(item.submitUser) ? defaultSubmitter : item.submitUser.trim();
                row.createCell(6).setCellValue(blankToDash(who));
            }
            for (int c = 0; c < HEADERS.length; c++) {
                sheet.autoSizeColumn(c);
            }
            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("生成库存 MC 变更 Excel 失败: " + ex.getMessage(), ex);
        }
    }

    public static String defaultFileName() {
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date());
        return "库存项目变更_" + ts + ".xlsx";
    }

    private static String blankToDash(String value) {
        return isBlank(value) ? "—" : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
