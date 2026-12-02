package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 生成结束后的对照：项目表里每个项目号那一行的「机种-DP/MRP」（含改名后的这一列），
 * 只要出现在公共坑位 PCS_DP_DETAIL 的「项目号」或「机种」任一列，就算对上。
 * 对不上只返回提示，不改文件，也不让生成失败。
 */
public final class ModelProdSalesPcsModelMatchSupport {

    private ModelProdSalesPcsModelMatchSupport() {
    }

    public static List<String> unmatched(byte[] workbookBytes, byte[] pcsBytes) {
        if (workbookBytes == null || workbookBytes.length == 0) {
            return new ArrayList<String>();
        }
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(workbookBytes, "机种对照")) {
            return unmatched(workbook, pcsBytes);
        } catch (Exception ex) {
            return new ArrayList<String>();
        }
    }

    public static List<String> unmatched(Workbook workbook, byte[] pcsBytes) {
        List<String> out = new ArrayList<String>();
        if (workbook == null) {
            return out;
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(workbook);
        if (project == null) {
            return out;
        }
        int header = findHeader(project, "项目号", "机种-DP/MRP", true);
        if (header < 0) {
            return out;
        }
        int codeCol = columnOf(project, header, "项目号", true);
        int modelCol = columnOf(project, header, "机种-DP/MRP", true);
        if (codeCol < 0 || modelCol < 0) {
            return out;
        }
        String modelLabel = ModelProdSalesCellReader.read(project, header, modelCol);
        if (modelLabel.isEmpty()) {
            modelLabel = "机种-DP/MRP";
        }
        Set<String> pcsCodes = new LinkedHashSet<String>();
        Set<String> pcsModels = new LinkedHashSet<String>();
        String pcsProblem = loadPcs(pcsBytes, pcsCodes, pcsModels);
        if (pcsProblem != null) {
            if (hasAnyProjectCode(project, header, codeCol)) {
                out.add(pcsProblem);
            }
            return out;
        }
        int last = project.getLastRowNum();
        Set<String> seen = new LinkedHashSet<String>();
        for (int r = header + 1; r <= last; r++) {
            String code = ModelProdSalesCellReader.read(project, r, codeCol);
            if (code.isEmpty()) {
                continue;
            }
            String model = ModelProdSalesCellReader.read(project, r, modelCol);
            String key = code + "\n" + model;
            if (!seen.add(key)) {
                continue;
            }
            if (pcsCodes.contains(model) || pcsModels.contains(model)) {
                continue;
            }
            if (model.isEmpty()) {
                out.add("项目号 " + code + " 没有填写「" + modelLabel + "」，PCS_DP_DETAIL 的「项目号」「机种」都对不上");
            } else {
                out.add("项目号 " + code + " 的「" + modelLabel + "」" + model
                        + " 在 PCS_DP_DETAIL 的「项目号」「机种」里都没有");
            }
        }
        return out;
    }

    private static boolean hasAnyProjectCode(Sheet project, int header, int codeCol) {
        int last = project.getLastRowNum();
        for (int r = header + 1; r <= last; r++) {
            if (!ModelProdSalesCellReader.read(project, r, codeCol).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** @return 坑位不可用时的一句提示；可用时返回 null，并把两列放进集合 */
    private static String loadPcs(byte[] pcsBytes, Set<String> codes, Set<String> models) {
        if (pcsBytes == null || pcsBytes.length == 0) {
            return "公共坑位没有 PCS_DP_DETAIL，这次没有核对「机种-DP/MRP」";
        }
        try (Workbook pcs = ModelProdSalesPoiBootstrap.openWorkbook(pcsBytes, "PCS对照")) {
            Sheet sheet = findPcsSheet(pcs);
            if (sheet == null) {
                return "公共坑位 PCS_DP_DETAIL 里没有可用的表，这次没有核对「机种-DP/MRP」";
            }
            int header = findHeader(sheet, "项目号", "机种", false);
            if (header < 0) {
                return "PCS_DP_DETAIL 里没有同时找到「项目号」和「机种」列，这次没有核对";
            }
            int codeCol = columnOf(sheet, header, "项目号", false);
            int modelCol = columnOf(sheet, header, "机种", false);
            int last = sheet.getLastRowNum();
            for (int r = header + 1; r <= last; r++) {
                String code = ModelProdSalesCellReader.read(sheet, r, codeCol);
                String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
                if (!code.isEmpty()) {
                    codes.add(code);
                }
                if (!model.isEmpty()) {
                    models.add(model);
                }
            }
            return null;
        } catch (Exception ex) {
            return "公共坑位 PCS_DP_DETAIL 打不开，这次没有核对「机种-DP/MRP」";
        }
    }

    private static Sheet findPcsSheet(Workbook workbook) {
        Sheet named = workbook.getSheet(ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
        if (named != null) {
            return named;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet != null && ModelProdSalesConstants.sheetNameMatchesSlot(
                    sheet.getSheetName(), ModelProdSalesConstants.SHEET_PCS_DP_DETAIL)) {
                return sheet;
            }
        }
        if (workbook.getNumberOfSheets() == 1) {
            return workbook.getSheetAt(0);
        }
        return null;
    }

    private static int findHeader(Sheet sheet, String left, String right, boolean lineage) {
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, left, lineage) >= 0 && columnOf(sheet, r, right, lineage) >= 0) {
                return r;
            }
        }
        return -1;
    }

    private static int columnOf(Sheet sheet, int row0, String header, boolean lineage) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (lineage ? ModelProdSalesHeaderNames.same(header, text) : header.equals(text)) {
                return c;
            }
        }
        return -1;
    }
}
