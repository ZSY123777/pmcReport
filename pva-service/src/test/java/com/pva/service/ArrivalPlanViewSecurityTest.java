package com.pva.service;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 安全性验证：别人的行「取消隐藏」后**不能**读出内容。
 */
class ArrivalPlanViewSecurityTest {

    private static final String FILE =
            "data/arrival-plan-archive/3a6e1f7e3cc8402c8f7bd5f850256d9b.xlsx";

    @BeforeAll
    static void relaxZipLimit() {
        // 源文件 styles.xml 有 15MB 全是重复样式，压缩率极高（ratio 0.0099 < 0.01 阈值），
        // 默认会被 POI 判成 zip bomb。这是**测试环境的保护阈值**，
        // ONLYOFFICE 走自己的解析器，不受此限制。
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    @Test
    void hiddenRowsHaveNoContent() throws Exception {
        byte[] src = Files.readAllBytes(Paths.get(FILE));
        ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(src);

        String me = null;
        for (String o : scan.owners) {
            String p = ArrivalPlanArchiveFilter.plainName(o);
            if (!p.isEmpty()) {
                me = p;
                break;
            }
        }
        System.out.println("以 " + me + " 的身份生成视图");

        ArrivalPlanFastViewService svc = new ArrivalPlanFastViewService();
        byte[] view = svc.build(src, scan, me, false).data;
        System.out.println("视图大小 = " + (view.length / 1024) + "KB");

        DataFormatter fmt = new DataFormatter();
        int hiddenRows = 0;
        int nonEmptyHiddenCells = 0;
        int visibleOwnRows = 0;
        int originalHidden = 0;

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(view))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sh = wb.getSheetAt(i);
                int hdr = ArrivalPlanArchiveFilter.findHeaderRow(sh, fmt);
                int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sh, hdr, fmt);
                String sname = sh.getSheetName();
                if (ownerCol < 0) {
                    continue;
                }
                for (int r = hdr + 1; r <= sh.getLastRowNum(); r++) {
                    Row row = sh.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    String owner = ArrivalPlanArchiveFilter.cellText(row, ownerCol, fmt);
                    boolean mine = ArrivalPlanArchiveFilter.isMine(owner, me);
                    if (!row.getZeroHeight()) {
                        if (mine) {
                            visibleOwnRows++;
                        }
                        continue;
                    }
                    // 是隐藏行：区分「本来就隐藏的」和「因为人员过滤才隐藏的」
                    if (mine) {
                        // 本人的行被隐藏 → 说明是原文件自带的隐藏（如辅助行）
                        originalHidden++;
                        continue;
                    }
                    // 别人的行：必须被隐藏 **且内容清空**
                    hiddenRows++;
                    for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                        if (c == ownerCol) {
                            continue;
                        }
                        Cell cell = row.getCell(c);
                        if (cell == null) {
                            continue;
                        }
                        if (!ArrivalPlanArchiveFilter.cellText(cell, fmt).isEmpty()) {
                            nonEmptyHiddenCells++;
                            if (nonEmptyHiddenCells <= 3) {
                                System.out.println("  泄露! sheet=" + sname
                                        + " r=" + (r + 1) + " c=" + c);
                            }
                        }
                    }
                }
            }
        }

        System.out.println();
        System.out.println("别人的行(应已清空)     = " + hiddenRows);
        System.out.println("其中仍非空的单元格     = " + nonEmptyHiddenCells);
        System.out.println("本人的可见行           = " + visibleOwnRows);
        System.out.println("原文件自带隐藏(本人行) = " + originalHidden);

        assertTrue(hiddenRows > 0, "应当有别人的行被隐藏");
        assertTrue(visibleOwnRows > 0, "本人应当能看到自己的行");
        assertEquals(0, nonEmptyHiddenCells,
                "别人的行必须内容为空（取消隐藏就泄露了）");
    }
}