package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFVMLDrawing;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PpDetailNotesVmlInspectTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    void inspect_vml_drawing() throws Exception {
        Map<String, Object> row = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo FROM dbo.PP_ProdDetail ORDER BY UploadTime DESC").stream()
                .findFirst().orElse(null);
        assumeTrue(row != null);
        String user = String.valueOf(row.get("UploadUser")).trim();
        String ver = String.valueOf(row.get("VersionNo")).trim();

        byte[] bytes = planService.exportExcel(user, ver, null, null, "full");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                XSSFSheet sheet = wb.getSheetAt(i);
                String name = wb.getSheetName(i);
                XSSFVMLDrawing vml = sheet.getVMLDrawing(false);
                int shapes = 0;
                if (vml != null && vml.getDocument() != null) {
                    org.w3c.dom.Node root = vml.getDocument().getDomNode();
                    if (root != null && root.hasChildNodes()) {
                        org.w3c.dom.NodeList children = root.getChildNodes();
                        for (int j = 0; j < children.getLength(); j++) {
                            String n = children.item(j).getLocalName();
                            if (n == null) n = children.item(j).getNodeName();
                            if ("shape".equals(n)) shapes++;
                        }
                    }
                }
                System.out.println(name + " -> shapes=" + shapes + " vml=" + (vml != null));
            }
        }
    }
}
