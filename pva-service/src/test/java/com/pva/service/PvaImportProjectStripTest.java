package com.pva.service;

import com.pva.excel.ColumnDef;
import com.pva.excel.ColumnType;
import com.pva.excel.TableSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;

class PvaImportProjectStripTest {

    @Test
    void stripSapImportedProjectColumns_clearsProjectFields() {
        TableSpec spec = TableSpec.of("rdInventory", "PVA_RdInventory", "库存", true,
                new ColumnDef("工厂", "Plant", ColumnType.STRING),
                new ColumnDef("物料", "MaterialNo", ColumnType.STRING),
                new ColumnDef("项目", "ProjectName", ColumnType.STRING),
                new ColumnDef("项目号", "ProjectNo", ColumnType.STRING));

        Object[] row = new Object[]{"1000", "130-0070", "[500341]PR残留", "500341"};
        List<Object[]> rows = new ArrayList<Object[]>();
        rows.add(row);

        PvaImportService.stripSapImportedProjectColumns(spec, rows);

        assertNull(row[2]);
        assertNull(row[3]);
    }
}
