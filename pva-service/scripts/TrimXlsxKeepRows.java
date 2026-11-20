import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 快速剪裁：复制前 N 行到新簿（保留样式），瓶颈分机种只留 1 个。 */
public class TrimXlsxKeepRows {

    private static final Set<String> BN_KEEP = new LinkedHashSet<String>(Arrays.asList(
            "大替代组", "投产计划", "BOM清单", "物料主数据", "RD总需求",
            "库存数据", "库存禁用", "到料计划", "库位归属", "需求汇总", "瓶颈汇总"
    ));

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("usage: TrimXlsxKeepRows bn|rd src.xlsx out.xlsx");
            System.exit(1);
        }
        String mode = args[0];
        Path src = Path.of(args[1]);
        Path out = Path.of(args[2]);
        Files.createDirectories(out.getParent());
        System.out.println("load " + src + " size=" + Files.size(src));
        try (FileInputStream in = new FileInputStream(src.toFile());
             XSSFWorkbook srcWb = new XSSFWorkbook(in);
             XSSFWorkbook dstWb = new XSSFWorkbook()) {
            Map<Integer, CellStyle> styleMap = new HashMap<Integer, CellStyle>();
            if ("bn".equals(mode)) {
                copyBn(srcWb, dstWb, styleMap);
            } else if ("rd".equals(mode)) {
                copyRd(srcWb, dstWb, styleMap);
            } else {
                throw new IllegalArgumentException("mode bn|rd");
            }
            try (FileOutputStream fos = new FileOutputStream(out.toFile())) {
                dstWb.write(fos);
            }
        }
        System.out.println("wrote " + out + " size=" + Files.size(out));
    }

    private static void copyBn(XSSFWorkbook src, XSSFWorkbook dst, Map<Integer, CellStyle> styleMap) {
        String keepModel = null;
        for (int i = 0; i < src.getNumberOfSheets(); i++) {
            String name = src.getSheetName(i);
            if ("Sheet1".equals(name)) {
                continue;
            }
            boolean isRaw = BN_KEEP.contains(name);
            if (!isRaw) {
                if (keepModel != null) {
                    continue;
                }
                keepModel = name;
            }
            int keep = keepRowsFor(name);
            copySheet(src.getSheetAt(i), dst, name, keep, styleMap);
            System.out.println("copy " + name + " rows1.." + keep);
        }
        System.out.println("model=" + keepModel);
    }

    private static void copyRd(XSSFWorkbook src, XSSFWorkbook dst, Map<Integer, CellStyle> styleMap) {
        String prefer = null;
        for (String cand : new String[]{"RD需求汇总", "需求汇总"}) {
            if (src.getSheetIndex(cand) >= 0) {
                prefer = cand;
                break;
            }
        }
        if (prefer == null) {
            prefer = src.getSheetName(0);
        }
        copySheet(src.getSheet(prefer), dst, "RD需求汇总", 7, styleMap);
        System.out.println("copy RD需求汇总 from " + prefer + " rows1..7");
    }

    private static int keepRowsFor(String name) {
        if ("投产计划".equals(name) || "BOM清单".equals(name)) {
            return 9;
        }
        if ("RD总需求".equals(name) || "需求汇总".equals(name) || "瓶颈汇总".equals(name)) {
            return 7;
        }
        if (BN_KEEP.contains(name)) {
            return 6;
        }
        return 11;
    }

    private static void copySheet(Sheet srcSheet, XSSFWorkbook dstWb, String name, int keepRows1,
                                  Map<Integer, CellStyle> styleMap) {
        XSSFSheet dst = dstWb.createSheet(name);
        int maxCol = 0;
        for (int r = 0; r < keepRows1; r++) {
            Row srcRow = srcSheet.getRow(r);
            if (srcRow == null) {
                continue;
            }
            Row dstRow = dst.createRow(r);
            dstRow.setHeight(srcRow.getHeight());
            short last = srcRow.getLastCellNum();
            if (last < 0) {
                continue;
            }
            maxCol = Math.max(maxCol, last);
            for (int c = 0; c < last; c++) {
                Cell sc = srcRow.getCell(c);
                if (sc == null) {
                    continue;
                }
                Cell dc = dstRow.createCell(c);
                copyCell(sc, dc, dstWb, styleMap);
            }
        }
        for (int c = 0; c < maxCol; c++) {
            dst.setColumnWidth(c, srcSheet.getColumnWidth(c));
        }
        if (srcSheet.getRow(0) != null) {
            dst.createFreezePane(srcSheet.getPaneInformation() != null
                    ? srcSheet.getPaneInformation().getVerticalSplitLeftColumn() : 0,
                    srcSheet.getPaneInformation() != null
                            ? srcSheet.getPaneInformation().getHorizontalSplitTopRow() : 0);
        }
        for (int i = 0; i < srcSheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = srcSheet.getMergedRegion(i);
            if (region.getFirstRow() < keepRows1 && region.getLastRow() < keepRows1) {
                dst.addMergedRegion(region);
            }
        }
        if (srcSheet instanceof XSSFSheet) {
            ((XSSFSheet) srcSheet).getCTWorksheet();
        }
    }

    private static void copyCell(Cell sc, Cell dc, Workbook dstWb, Map<Integer, CellStyle> styleMap) {
        CellStyle srcStyle = sc.getCellStyle();
        if (srcStyle != null) {
            int key = System.identityHashCode(srcStyle);
            CellStyle dstStyle = styleMap.get(key);
            if (dstStyle == null) {
                dstStyle = dstWb.createCellStyle();
                dstStyle.cloneStyleFrom(srcStyle);
                styleMap.put(key, dstStyle);
            }
            dc.setCellStyle(dstStyle);
        }
        CellType type = sc.getCellType();
        if (type == CellType.FORMULA) {
            try {
                dc.setCellFormula(sc.getCellFormula());
            } catch (Exception ex) {
                dc.setCellValue(sc.toString());
            }
            return;
        }
        if (type == CellType.NUMERIC) {
            dc.setCellValue(sc.getNumericCellValue());
        } else if (type == CellType.BOOLEAN) {
            dc.setCellValue(sc.getBooleanCellValue());
        } else if (type == CellType.STRING) {
            dc.setCellValue(sc.getStringCellValue());
        } else if (type == CellType.BLANK) {
            // keep style only
        } else {
            dc.setCellValue(sc.toString());
        }
    }
}
