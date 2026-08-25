/**
 * 摘自 ExcelFileService / ExcelFileServiceImpl
 * LPlanExportNotifyService.sendGeneratedExport 在无上传文件时调用此方法生成 xlsx。
 * 原实现文件还包含模板导出等无关逻辑，未整文件拷贝。
 */

// ExcelFileService.java
byte[] exportLplanSheetsWorkbook(Integer year) throws Exception;

// ExcelFileServiceImpl.java
@Override
public byte[] exportLplanSheetsWorkbook(Integer year) throws Exception {
    int yearParam = year != null ? year : LocalDateTime.now().getYear();
    IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
    try (XSSFWorkbook workbook = new XSSFWorkbook()) {
        fillLplanDataSheets(workbook, yearParam);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        return out.toByteArray();
    }
}

private void fillLplanDataSheets(Workbook workbook, int yearParam) throws Exception {
    // 光学 lPlanService.getBasicData → sheet「光学」
    // PCBA lPlanPcbaService.getPcbaData → sheet「PCBA」
    // BOM lPlanBomService.getBomData → sheet「项目BOM」
}
