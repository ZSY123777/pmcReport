package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;

/**
 * 本地诊断：手改上传「产销_公式_2月」对 2027-02 为何表头不过。
 * 不是常驻回归；文件不存在时跳过。
 */
class DiagFebHeaderUploadTest {

    @Test
    void printIssuesForDownloadedFebFile() throws Exception {
        Path path = Path.of("C:/Users/jinrong.lai/Downloads/产销_公式_2月 (2).xlsx");
        if (!Files.isRegularFile(path)) {
            System.out.println("SKIP no file: " + path);
            return;
        }
        byte[] bytes = Files.readAllBytes(path);
        YearMonth selected = YearMonth.of(2027, 2);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, path.getFileName().toString())) {
            ModelProdSalesRollupHeaderValidator.ValidateResult vr =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(
                            wb, path.getFileName().toString(), selected);
            System.out.println("issues=" + vr.issues.size() + " suggested=" + vr.suggestedPeriod);
            for (ModelProdSalesRollupHeaderIssues issue : vr.issues) {
                System.out.println("--- sheet=" + issue.getSheetName()
                        + " note=" + issue.getNote());
                List<String> missing = issue.getMissingHeaders();
                List<String> unexpected = issue.getUnexpectedHeaders();
                System.out.println("missing(" + (missing == null ? 0 : missing.size()) + ")="
                        + preview(missing, 40));
                System.out.println("unexpected(" + (unexpected == null ? 0 : unexpected.size()) + ")="
                        + preview(unexpected, 40));
            }
        }
    }

    private static String preview(List<String> list, int n) {
        if (list == null || list.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size() && i < n; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(list.get(i));
        }
        if (list.size() > n) {
            sb.append(", ... +").append(list.size() - n);
        }
        sb.append("]");
        return sb.toString();
    }
}
