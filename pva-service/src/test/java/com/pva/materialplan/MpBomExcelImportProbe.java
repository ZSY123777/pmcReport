package com.pva.materialplan;

import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 本地探针：解析 RD 总需求 xlsx 的 BOM 页（preview，不入库）。
 */
public final class MpBomExcelImportProbe {

    private MpBomExcelImportProbe() {
    }

    public static void main(String[] args) throws Exception {
        byte[] bytes;
        String name;
        if (args.length > 0 && "-self".equals(args[0])) {
            bytes = buildSampleRdBomSheet();
            name = "sample-rd-bom.xlsx";
        } else {
            String path = args.length > 0 ? args[0] : "D:\\h\\RD物料总需求--2026(2).xlsx";
            Path file = Paths.get(path);
            if (!Files.isRegularFile(file)) {
                System.err.println("文件不存在: " + path);
                System.exit(1);
            }
            bytes = Files.readAllBytes(file);
            name = file.getFileName().toString();
        }
        MockMultipartFile multipart = new MockMultipartFile(
                "file", name,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                bytes);

        MpBomExcelImportService svc = new MpBomExcelImportService(new StubMaintain());
        java.util.Map<String, Object> out = svc.importExcel(multipart, "import-probe", true);
        System.out.println("sheetName=" + out.get("sheetName"));
        System.out.println("rows=" + out.get("rows"));
        System.out.println("matchedHeaders=" + out.get("matchedHeaders"));
        System.out.println("headerRowIndex=" + out.get("headerRowIndex"));
        System.out.println("models=" + out.get("models"));
        System.out.println("skippedRows=" + out.get("skippedRows"));
        System.out.println("OK");
    }

    /** 仿 RD 整包：第 4 行表头 + 2 行 BOM 数据 */
    private static byte[] buildSampleRdBomSheet() throws Exception {
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        org.apache.poi.ss.usermodel.Sheet sh = wb.createSheet(MpDemandExportSheets.BOM_DEMAND);
        sh.createRow(0).createCell(0).setCellValue("RD物料总需求 样例");
        org.apache.poi.ss.usermodel.Row hdr = sh.createRow(3);
        String[] labels = {
                "辅助列-公式", "项目组", "物料类型", "机种", "项目代码", "制程端/PCBA料号",
                "PCBA/EVB版本", "Top PN", "Parent PN", "BOM料号", "Qty-BOM"
        };
        for (int i = 0; i < labels.length; i++) {
            hdr.createCell(i).setCellValue(labels[i]);
        }
        org.apache.poi.ss.usermodel.Row r1 = sh.createRow(4);
        r1.createCell(2).setCellValue("原材料");
        r1.createCell(3).setCellValue("TEST-MODEL");
        r1.createCell(4).setCellValue("P001");
        r1.createCell(9).setCellValue("500-TEST-1");
        r1.createCell(10).setCellValue(2);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        wb.write(bos);
        wb.close();
        return bos.toByteArray();
    }

    /** preview 模式不会调用 saveBom */
    private static final class StubMaintain extends MpMaintainService {
        StubMaintain() {
            super(null);
        }
    }
}