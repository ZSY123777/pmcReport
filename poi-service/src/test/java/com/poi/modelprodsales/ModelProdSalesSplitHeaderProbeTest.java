package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Properties;

class ModelProdSalesSplitHeaderProbeTest {
    @Test
    void sourceTopVisibility() throws Exception {
        Properties p = new Properties();
        for (String line : Files.readAllLines(Paths.get("d:/report/部署脚本/scripts/local-app-secrets.env"), StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#") || !t.contains("=")) continue;
            int i = t.indexOf("=");
            p.setProperty(t.substring(0, i).trim(), t.substring(i + 1).trim());
        }
        Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        byte[] rollup;
        try (Connection c = DriverManager.getConnection(p.getProperty("POI_DB_URL"), p.getProperty("POI_DB_USER"), p.getProperty("POI_DB_PASSWORD"));
             PreparedStatement ps = c.prepareStatement(
                     "SELECT TOP 1 COALESCE(d.file_data, e.file_data) FROM excel_files m "
                             + "LEFT JOIN excel_file_data d ON d.file_id=m.id LEFT JOIN excel_files e ON e.id=m.id "
                             + "WHERE m.file_category=N'model_prod_sales_rollup' AND ISNULL(m.delete_status,N'')<>N'被删除' "
                             + "ORDER BY m.upload_time DESC, m.id DESC");
             ResultSet rs = ps.executeQuery()) {
            rollup = rs.next() ? rs.getBytes(1) : null;
        }
        try (XSSFWorkbook src = new XSSFWorkbook(new ByteArrayInputStream(rollup))) {
            XSSFSheet sheet = src.getSheet("1000");
            int header = ModelProdSalesLayout.rowHeader() - 1;
            System.out.println("header=" + (header+1) + " outlineLevelRow=" + sheet.getRow(1).getCTRow().getOutlineLevel());
            for (int r = 0; r <= header + 15; r++) {
                Row row = sheet.getRow(r);
                boolean zh = row != null && row.getZeroHeight();
                short ol = 0;
                boolean collapsed = false;
                if (row instanceof org.apache.poi.xssf.usermodel.XSSFRow) {
                    ol = ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow().getOutlineLevel();
                    collapsed = ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow().getCollapsed();
                }
                String cat = ModelProdSalesCellReader.read(sheet, r, ModelProdSalesLayout.COL_ITEM);
                System.out.println("r"+(r+1)+" zh="+zh+" ol="+ol+" collapsed="+collapsed+" cat=["+(cat==null?"":cat)+"]");
            }
        }
    }
}