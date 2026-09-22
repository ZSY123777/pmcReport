package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 源表周期列（投产计划 / RD / 到料）。 */
final class BnPeriodCol implements BnPeriodLayout.ColLabel {

    final int col;
    final String label;

    BnPeriodCol(int col, String label) {
        this.col = col;
        this.label = label;
    }

    @Override
    public int getCol() {
        return col;
    }

    @Override
    public String getLabel() {
        return label;
    }

    static List<BnPeriodCol> load(JdbcTemplate jdbc, String table, String user, int firstExportCol) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + " AND PeriodColNo IS NOT NULL AND PeriodColNo > 0 "
                        + "ORDER BY PeriodColNo, PeriodLabel", user);
        List<BnPeriodCol> periods = new ArrayList<BnPeriodCol>();
        int exportCol = firstExportCol;
        for (Map<String, Object> row : rows) {
            String label = BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel")));
            periods.add(new BnPeriodCol(exportCol++, label));
        }
        return periods;
    }
}
