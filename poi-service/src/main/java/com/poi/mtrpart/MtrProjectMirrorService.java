package com.poi.mtrpart;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 每天把料号查询库四个视图全量抄到主库。项目号、大机种改写只读本地副本。
 */
@Slf4j
@Service
public class MtrProjectMirrorService {

    static final String PROJECT_TABLE = "mtr_mirror_project_relation";

    private static final String[][] VIEWS = {
            {"Vw_MtrProjectRelation", PROJECT_TABLE},
            {"Vw_MtrMpnRelation", "mtr_mirror_mpn_relation"},
            {"Vw_MtrBasicInfo", "mtr_mirror_basic_info"},
            {"VW_AllMtrRevsNew", "mtr_mirror_all_mtr_revs"}
    };

    private static volatile JdbcTemplate budgetJdbc;

    private final JdbcTemplate mtrJdbc;
    private final JdbcTemplate budget;

    public MtrProjectMirrorService(@Qualifier("mtrDbJdbcTemplate") JdbcTemplate mtrJdbc,
                                   DataSource budgetDataSource) {
        this.mtrJdbc = mtrJdbc;
        this.budget = new JdbcTemplate(budgetDataSource);
        budgetJdbc = this.budget;
    }

    public void copyAll() {
        for (int i = 0; i < VIEWS.length; i++) {
            copyOne(VIEWS[i][0], VIEWS[i][1]);
        }
    }

    /**
     * 保存时按项目号对本地项目库的项目名。只返回差异，不改数据、不拦截保存。
     * 项目库还没抄过来时返回空列表。
     */
    public static List<Map<String, Object>> nameWarnings(List<Map<String, String>> suites) {
        List<Map<String, Object>> warnings = new ArrayList<Map<String, Object>>();
        JdbcTemplate jdbc = budgetJdbc;
        if (jdbc == null || suites == null || suites.isEmpty() || !tableReady(jdbc)) {
            return warnings;
        }
        Map<String, String[]> cache = new HashMap<String, String[]>();
        for (int i = 0; i < suites.size(); i++) {
            Map<String, String> fields = suites.get(i);
            if (fields == null) {
                continue;
            }
            String code = suiteValue(fields, "项目号");
            if (code.isEmpty()) {
                continue;
            }
            String name = suiteValue(fields, "大机种");
            if (name.isEmpty()) {
                name = text(fields.get("项目名称"));
            }
            String[] hit = byCode(jdbc, cache, code);
            String latest = hit == null ? "" : text(hit[1]);
            if (latest.isEmpty()) {
                continue;
            }
            String kind;
            if (name.isEmpty()) {
                kind = "empty";
            } else if (!sameName(name, latest)) {
                kind = "mismatch";
            } else {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("index", Integer.valueOf(i + 1));
            item.put("code", code);
            item.put("current", name);
            item.put("latest", latest);
            item.put("kind", kind);
            warnings.add(item);
        }
        return warnings;
    }

    /** 机种-DP/MRP 对 PartNo，对上就改写项目号和项目名称。对不上再用项目号对 ProjCode，只补大机种。 */
    public static void rewriteSheet(Sheet sheet) {
        JdbcTemplate jdbc = budgetJdbc;
        if (jdbc == null || sheet == null || !tableReady(jdbc)) {
            return;
        }
        int header = findHeader(sheet);
        if (header < 0) {
            return;
        }
        int projectCol = columnOf(sheet, header, "项目号");
        int majorCol = columnOf(sheet, header, "大机种");
        int modelCol = columnOf(sheet, header, "机种-DP/MRP");
        if (projectCol < 0 && majorCol < 0) {
            return;
        }
        Map<String, String[]> byPart = new HashMap<String, String[]>();
        Map<String, String[]> byCode = new HashMap<String, String[]>();
        int last = sheet.getLastRowNum();
        List<String> models = new ArrayList<String>();
        List<String> codes = new ArrayList<String>();
        for (int r = header + 1; r <= last; r++) {
            if (isFormula(sheet, r, modelCol) || isFormula(sheet, r, projectCol)) {
                continue;
            }
            String model = read(sheet, r, modelCol);
            String project = read(sheet, r, projectCol);
            if (!model.isEmpty() && !models.contains(model)) {
                models.add(model);
            }
            if (!project.isEmpty() && !codes.contains(project)) {
                codes.add(project);
            }
        }
        preload(jdbc, byPart, models, "PartNo");
        preload(jdbc, byCode, codes, "ProjCode");
        for (int r = header + 1; r <= last; r++) {
            if (isFormula(sheet, r, modelCol) || isFormula(sheet, r, projectCol)) {
                continue;
            }
            String model = read(sheet, r, modelCol);
            String project = read(sheet, r, projectCol);
            if (model.isEmpty() && project.isEmpty()) {
                continue;
            }
            String[] hit = model.isEmpty() ? null : byPart(jdbc, byPart, model);
            if (hit != null) {
                writeText(sheet, r, projectCol, hit[0]);
                writeText(sheet, r, majorCol, hit[1]);
                continue;
            }
            if (!project.isEmpty() && majorCol >= 0) {
                String[] by = byCode(jdbc, byCode, project);
                if (by != null && !by[1].isEmpty()) {
                    writeText(sheet, r, majorCol, by[1]);
                }
            }
        }
    }

    private void copyOne(String view, String table) {
        final String sql = "SELECT * FROM " + view;
        try {
            Integer copied = mtrJdbc.query(sql,
                    (org.springframework.jdbc.core.ResultSetExtractor<Integer>) rs -> writeTable(rs, table));
            log.info("料号视图已全量复制 {} -> dbo.{}，{} 行", view, table, copied);
        } catch (RuntimeException ex) {
            log.warn("料号视图复制失败 {} : {}", view, ex.getMessage());
        }
    }

    private Integer writeTable(ResultSet rs, String table) throws java.sql.SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int n = meta.getColumnCount();
        List<String> names = new ArrayList<String>();
        List<String> types = new ArrayList<String>();
        for (int c = 1; c <= n; c++) {
            String name = meta.getColumnLabel(c);
            if (name == null || name.trim().isEmpty()) {
                name = "c" + c;
            }
            names.add(name.trim());
            types.add(sqlType(meta.getColumnType(c), meta.getPrecision(c)));
        }
        budget.execute("IF OBJECT_ID(N'dbo." + table + "', N'U') IS NOT NULL DROP TABLE dbo." + table);
        StringBuilder create = new StringBuilder();
        create.append("CREATE TABLE dbo.").append(table).append(" (");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                create.append(',');
            }
            create.append('[').append(names.get(i).replace("]", "]]")).append("] ").append(types.get(i));
            create.append(" NULL");
        }
        create.append(')');
        budget.execute(create.toString());
        if (names.isEmpty()) {
            return Integer.valueOf(0);
        }
        StringBuilder insert = new StringBuilder();
        insert.append("INSERT INTO dbo.").append(table).append(" (");
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                insert.append(',');
                marks.append(',');
            }
            insert.append('[').append(names.get(i).replace("]", "]]")).append(']');
            marks.append('?');
        }
        insert.append(") VALUES (").append(marks).append(')');
        List<Object[]> batch = new ArrayList<Object[]>();
        int count = 0;
        while (rs.next()) {
            Object[] row = new Object[n];
            for (int c = 1; c <= n; c++) {
                row[c - 1] = rs.getObject(c);
            }
            batch.add(row);
            count++;
            if (batch.size() >= 40) {
                budget.batchUpdate(insert.toString(), batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            budget.batchUpdate(insert.toString(), batch);
        }
        return Integer.valueOf(count);
    }

    private static String sqlType(int jdbcType, int precision) {
        if (jdbcType == Types.INTEGER || jdbcType == Types.BIGINT || jdbcType == Types.SMALLINT
                || jdbcType == Types.TINYINT) {
            return "BIGINT";
        }
        if (jdbcType == Types.DECIMAL || jdbcType == Types.NUMERIC || jdbcType == Types.DOUBLE
                || jdbcType == Types.FLOAT || jdbcType == Types.REAL) {
            return "FLOAT";
        }
        if (jdbcType == Types.BIT || jdbcType == Types.BOOLEAN) {
            return "BIT";
        }
        if (jdbcType == Types.DATE || jdbcType == Types.TIMESTAMP || jdbcType == Types.TIME) {
            return "DATETIME2";
        }
        if (precision > 400) {
            return "NVARCHAR(MAX)";
        }
        int len = precision > 0 ? precision : 200;
        if (len > 400) {
            len = 400;
        }
        return "NVARCHAR(" + len + ")";
    }

    private static boolean tableReady(JdbcTemplate jdbc) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sys.tables WHERE name = ?",
                    Integer.class, PROJECT_TABLE);
            return n != null && n.intValue() > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 一次查出全部键，避免每个项目各打一趟库。同一键多行时留 ProjCode 较小的那条。 */
    private static void preload(JdbcTemplate jdbc, Map<String, String[]> cache,
                                List<String> keys, String column) {
        List<String> pending = new ArrayList<String>();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            if (key != null && !key.isEmpty() && !cache.containsKey(key)) {
                pending.add(key);
            }
        }
        int from = 0;
        while (from < pending.size()) {
            int to = Math.min(pending.size(), from + 400);
            List<String> chunk = pending.subList(from, to);
            StringBuilder sql = new StringBuilder();
            sql.append("SELECT ").append(column).append(", ProjCode, ProjName FROM dbo.")
                    .append(PROJECT_TABLE).append(" WHERE ").append(column).append(" IN (");
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) {
                    sql.append(',');
                }
                sql.append('?');
            }
            sql.append(')');
            try {
                List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), chunk.toArray());
                for (int i = 0; i < rows.size(); i++) {
                    Map<String, Object> row = rows.get(i);
                    String key = text(row.get(column));
                    if (key.isEmpty()) {
                        continue;
                    }
                    String[] hit = new String[]{text(row.get("ProjCode")), text(row.get("ProjName"))};
                    String[] old = cache.get(key);
                    if (old == null || hit[0].compareTo(old[0]) < 0) {
                        cache.put(key, hit);
                    }
                }
            } catch (RuntimeException ex) {
                for (int i = 0; i < chunk.size(); i++) {
                    if (!cache.containsKey(chunk.get(i))) {
                        cache.put(chunk.get(i), null);
                    }
                }
            }
            from = to;
        }
        for (int i = 0; i < pending.size(); i++) {
            if (!cache.containsKey(pending.get(i))) {
                cache.put(pending.get(i), null);
            }
        }
    }

    private static String[] byPart(JdbcTemplate jdbc, Map<String, String[]> cache, String part) {
        if (cache.containsKey(part)) {
            return cache.get(part);
        }
        String[] hit = queryOne(jdbc, "PartNo", part);
        cache.put(part, hit);
        return hit;
    }

    private static String[] byCode(JdbcTemplate jdbc, Map<String, String[]> cache, String code) {
        if (cache.containsKey(code)) {
            return cache.get(code);
        }
        String[] hit = queryOne(jdbc, "ProjCode", code);
        cache.put(code, hit);
        return hit;
    }

    private static String[] queryOne(JdbcTemplate jdbc, String column, String value) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT TOP 1 ProjCode, ProjName FROM dbo." + PROJECT_TABLE
                            + " WHERE " + column + " = ? ORDER BY ProjCode",
                    value);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.get(0);
            return new String[]{text(row.get("ProjCode")), text(row.get("ProjName"))};
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 先取项目表头配置里这一列现在的名字，再读格子。旧名字上的值也能对上。 */
    public static String suiteValue(Map<String, String> fields, String logicalHeader) {
        if (fields == null || logicalHeader == null) {
            return "";
        }
        String current = ModelProdSalesHeaderNames.canonical("master", logicalHeader);
        if (current != null) {
            String direct = text(fields.get(current));
            if (!direct.isEmpty()) {
                return direct;
            }
        }
        return text(ModelProdSalesConstants.fixedFieldValue(fields, logicalHeader));
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /** 不换行空格、全角空格和普通空格看成同一种，避免看起来一样却被判成不同。 */
    private static boolean sameName(String left, String right) {
        return nameKey(left).equals(nameKey(right));
    }

    private static String nameKey(String value) {
        String normalized = java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFKC);
        StringBuilder out = new StringBuilder();
        boolean spaced = false;
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (Character.isWhitespace(ch) || Character.isSpaceChar(ch)) {
                spaced = true;
                continue;
            }
            if (spaced && out.length() > 0) {
                out.append(' ');
            }
            spaced = false;
            out.append(ch);
        }
        return out.toString();
    }

    private static int findHeader(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 40);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, "项目号") >= 0) {
                found = r;
            }
        }
        return found;
    }

    private static int columnOf(Sheet sheet, int row0, String header) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesHeaderNames.same(header, ModelProdSalesCellReader.read(sheet, row0, c))) {
                return c;
            }
        }
        return -1;
    }

    private static String read(Sheet sheet, int row, int col) {
        if (col < 0) {
            return "";
        }
        String text = ModelProdSalesCellReader.read(sheet, row, col);
        return text == null ? "" : text.trim();
    }

    private static boolean isFormula(Sheet sheet, int row0, int col) {
        if (col < 0) {
            return false;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(col);
        return cell != null && cell.getCellType() == CellType.FORMULA;
    }

    private static void writeText(Sheet sheet, int row0, int col, String value) {
        if (col < 0 || value == null || value.isEmpty()) {
            return;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return;
        }
        cell.setCellValue(value);
    }
}
