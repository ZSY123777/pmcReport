package com.poi.modelprodsales;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 排序映射：部门 + 速率，行序就是宏的优先级。
 * 表不存在时用截图里的默认顺序，不在读取时建表。保存时才建表并写入当前列表。
 */
@Component
public class ModelProdSalesSortMapSupport {

    static final String[][] DEFAULTS = {
            {"量产", "低速率"},
            {"量产", "200G"},
            {"量产", "400G"},
            {"量产", "800G"},
            {"量产", "1.6T"},
            {"RD", "低速率"},
            {"RD", "400G"},
            {"RD", "800G"},
            {"RD", "1.6T"},
            {"RD", "3.2T"},
            {"RD", "6.4T"},
            {"RD", "7.2T"},
            {"RD", "12.8T"},
            {"智禾", "低速率"},
            {"智禾", "200G"},
            {"智禾", "400G"},
            {"智禾", "800G"},
            {"智禾", "1.6T"}
    };

    private static final String ENSURE_TABLE =
            "IF OBJECT_ID(N'dbo.model_prod_sales_sort_map', N'U') IS NULL "
                    + "CREATE TABLE dbo.model_prod_sales_sort_map ("
                    + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                    + "dept NVARCHAR(64) NOT NULL, "
                    + "speed NVARCHAR(64) NOT NULL, "
                    + "sort_no INT NOT NULL, "
                    + "updated_by NVARCHAR(64) NULL, "
                    + "updated_at DATETIME2 NOT NULL CONSTRAINT DF_mps_sort_map_updated DEFAULT SYSDATETIME())";

    private static volatile ModelProdSalesSortMapSupport INSTANCE;

    @Autowired
    private DataSource dataSource;

    private volatile List<String[]> cached;
    private volatile String cachedSource = "default";

    @PostConstruct
    void register() {
        INSTANCE = this;
    }

    public static ModelProdSalesSortMapSupport tryGet() {
        return INSTANCE;
    }

    /** 生成表用。没有 Spring 或库不可用时返回默认顺序。 */
    public static List<String[]> currentRows() {
        ModelProdSalesSortMapSupport support = INSTANCE;
        if (support == null) {
            return copyDefaults();
        }
        return support.rows();
    }

    public List<String[]> rows() {
        List<String[]> hit = cached;
        if (hit != null) {
            return copy(hit);
        }
        synchronized (this) {
            if (cached != null) {
                return copy(cached);
            }
            load();
            return copy(cached);
        }
    }

    public String source() {
        rows();
        return cachedSource;
    }

    public List<Map<String, String>> viewRows() {
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        for (String[] row : rows()) {
            Map<String, String> item = new LinkedHashMap<String, String>();
            item.put("dept", row[0]);
            item.put("speed", row[1]);
            out.add(item);
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public void replaceAll(List<Map<String, String>> rawRows, String actor) {
        List<String[]> rows = normalize(rawRows);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute(ENSURE_TABLE);
        jdbc.update("DELETE FROM dbo.model_prod_sales_sort_map");
        String who = actor == null ? null : actor.trim();
        for (int i = 0; i < rows.size(); i++) {
            jdbc.update(
                    "INSERT INTO dbo.model_prod_sales_sort_map (dept, speed, sort_no, updated_by) VALUES (?, ?, ?, ?)",
                    rows.get(i)[0], rows.get(i)[1], Integer.valueOf(i + 1), who);
        }
        synchronized (this) {
            cached = rows;
            cachedSource = "db";
        }
    }

    public void clearCache() {
        synchronized (this) {
            cached = null;
        }
    }

    private void load() {
        try {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dbo.model_prod_sales_sort_map", Integer.class);
            if (count == null || count.intValue() == 0) {
                cached = new ArrayList<String[]>();
                cachedSource = "db";
                return;
            }
            List<String[]> loaded = jdbc.query(
                    "SELECT dept, speed FROM dbo.model_prod_sales_sort_map ORDER BY sort_no, id",
                    (rs, rowNum) -> new String[]{rs.getString(1), rs.getString(2)});
            cached = loaded == null ? new ArrayList<String[]>() : loaded;
            cachedSource = "db";
        } catch (Exception ex) {
            cached = copyDefaults();
            cachedSource = "default";
        }
    }

    static List<String[]> normalize(List<Map<String, String>> rawRows) {
        List<String[]> out = new ArrayList<String[]>();
        if (rawRows == null) {
            return out;
        }
        if (rawRows.size() > 200) {
            throw new IllegalArgumentException("排序映射最多 200 行");
        }
        Map<String, Integer> seen = new LinkedHashMap<String, Integer>();
        for (Map<String, String> raw : rawRows) {
            if (raw == null) {
                continue;
            }
            String dept = clean(raw.get("dept"));
            String speed = clean(raw.get("speed"));
            if (dept.isEmpty() && speed.isEmpty()) {
                continue;
            }
            if (dept.isEmpty() || speed.isEmpty()) {
                throw new IllegalArgumentException("排序映射的部门和速率都要填写");
            }
            if (dept.length() > 64 || speed.length() > 64) {
                throw new IllegalArgumentException("部门或速率最多 64 个字：" + dept + " / " + speed);
            }
            if (dept.indexOf('|') >= 0 || speed.indexOf('|') >= 0) {
                throw new IllegalArgumentException("部门或速率不能包含 | ：" + dept + " / " + speed);
            }
            String key = dept.toLowerCase(Locale.ROOT) + "|" + speed.toLowerCase(Locale.ROOT);
            if (seen.containsKey(key)) {
                throw new IllegalArgumentException("排序映射重复：" + dept + " / " + speed);
            }
            seen.put(key, Integer.valueOf(out.size()));
            out.add(new String[]{dept, speed});
        }
        return out;
    }

    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().replace('\u3000', ' ').replaceAll("\\s+", " ").trim();
    }

    private static List<String[]> copyDefaults() {
        return copy(java.util.Arrays.asList(DEFAULTS));
    }

    private static List<String[]> copy(List<String[]> rows) {
        List<String[]> out = new ArrayList<String[]>();
        if (rows == null) {
            return out;
        }
        for (String[] row : rows) {
            if (row == null || row.length < 2) {
                continue;
            }
            out.add(new String[]{row[0], row[1]});
        }
        return out;
    }
}
