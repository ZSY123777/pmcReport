package com.poi.modelprodsales;

import com.poi.entity.ModelProdSalesYearWindowRow;
import com.poi.mapper.ModelProdSalesYearWindowMapper;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 产销年度窗口。库空或读不到时用默认：2027-01 起，分厂 2027，项目 2027、2028。
 */
@Component
public class ModelProdSalesYearWindowSupport {

    public static final String DEFAULT_EFFECTIVE_FROM = "2027-01";
    public static final String DEFAULT_PLANT_YEARS = "2027";
    public static final String DEFAULT_PROJECT_YEARS = "2027,2028";

    private static volatile ModelProdSalesYearWindowSupport INSTANCE;

    @Autowired
    private ModelProdSalesYearWindowMapper mapper;

    private volatile Snapshot cached;

    @PostConstruct
    void register() {
        INSTANCE = this;
        current();
    }

    public static ModelProdSalesYearWindowSupport tryGet() {
        return INSTANCE;
    }

    /** 单测或不启 Spring 时的默认窗口。 */
    public static Snapshot defaults() {
        return new Snapshot(
                YearMonth.parse(DEFAULT_EFFECTIVE_FROM),
                parseYears(DEFAULT_PLANT_YEARS),
                parseYears(DEFAULT_PROJECT_YEARS),
                "default");
    }

    public Snapshot current() {
        Snapshot hit = cached;
        if (hit != null) {
            return hit;
        }
        synchronized (this) {
            if (cached != null) {
                return cached;
            }
            cached = readOrDefault();
            return cached;
        }
    }

    public Map<String, Object> view() {
        return viewOf(current());
    }

    public static Map<String, Object> defaultsView() {
        return viewOf(defaults());
    }

    private static Map<String, Object> viewOf(Snapshot snap) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("yearEffectiveFrom", snap.effectiveFrom.toString());
        out.put("yearPlantYears", toTextList(snap.plantYears));
        out.put("yearProjectYears", toTextList(snap.projectYears));
        out.put("yearPlantYearsText", joinYears(snap.plantYears));
        out.put("yearProjectYearsText", joinYears(snap.projectYears));
        out.put("yearWindowSource", snap.source);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> replace(String effectiveFrom, String plantYearsText, String projectYearsText,
                                       String username) {
        Snapshot snap = normalize(effectiveFrom, plantYearsText, projectYearsText);
        mapper.deleteAll();
        ModelProdSalesYearWindowRow row = new ModelProdSalesYearWindowRow();
        row.setEffectiveFrom(snap.effectiveFrom.toString());
        row.setPlantYears(joinYears(snap.plantYears));
        row.setProjectYears(joinYears(snap.projectYears));
        row.setUpdatedBy(StringUtils.hasText(username) ? username.trim() : null);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.insert(row);
        synchronized (this) {
            cached = new Snapshot(snap.effectiveFrom, snap.plantYears, snap.projectYears, "db");
        }
        return view();
    }

    public static Snapshot normalize(String effectiveFrom, String plantYearsText, String projectYearsText) {
        YearMonth from = parsePeriod(effectiveFrom);
        List<Integer> plant = parseYears(plantYearsText);
        List<Integer> project = parseYears(projectYearsText);
        if (plant.isEmpty()) {
            throw new IllegalArgumentException("分厂年度不能空");
        }
        if (project.isEmpty()) {
            throw new IllegalArgumentException("项目年度不能空");
        }
        if (plant.size() > ModelProdSalesLayout.MAX_YEARS || project.size() > ModelProdSalesLayout.MAX_YEARS) {
            throw new IllegalArgumentException("年度最多 " + ModelProdSalesLayout.MAX_YEARS + " 个");
        }
        for (Integer y : plant) {
            if (!project.contains(y)) {
                throw new IllegalArgumentException("项目年度必须包含全部分厂年度");
            }
        }
        return new Snapshot(from, plant, project, "db");
    }

    static YearMonth parsePeriod(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalArgumentException("生效起始月请按年-月填写，例如 2027-01");
        }
        String t = raw.trim();
        try {
            return YearMonth.parse(t);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("生效起始月请按年-月填写，例如 2027-01");
        }
    }

    static List<Integer> parseYears(String raw) {
        List<Integer> out = new ArrayList<Integer>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        for (String part : raw.split("[,，\\s]+")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            int y;
            try {
                y = Integer.parseInt(t);
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("年度须是四位年，例如 2027");
            }
            if (y < 2000 || y > 2100) {
                throw new IllegalArgumentException("年度须是四位年，例如 2027");
            }
            if (!out.contains(Integer.valueOf(y))) {
                out.add(Integer.valueOf(y));
            }
        }
        Collections.sort(out);
        return out;
    }

    private Snapshot readOrDefault() {
        try {
            ModelProdSalesYearWindowRow row = mapper.selectOneRow();
            if (row == null) {
                return defaults();
            }
            Snapshot snap = normalize(row.getEffectiveFrom(), row.getPlantYears(), row.getProjectYears());
            return new Snapshot(snap.effectiveFrom, snap.plantYears, snap.projectYears, "db");
        } catch (RuntimeException ex) {
            return defaults();
        }
    }

    private static List<String> toTextList(List<Integer> years) {
        List<String> out = new ArrayList<String>();
        for (Integer y : years) {
            out.add(String.valueOf(y));
        }
        return out;
    }

    static String joinYears(List<Integer> years) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < years.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(years.get(i));
        }
        return sb.toString();
    }

    public static final class Snapshot {
        public final YearMonth effectiveFrom;
        public final List<Integer> plantYears;
        public final List<Integer> projectYears;
        public final String source;

        Snapshot(YearMonth effectiveFrom, List<Integer> plantYears, List<Integer> projectYears, String source) {
            this.effectiveFrom = effectiveFrom;
            this.plantYears = Collections.unmodifiableList(new ArrayList<Integer>(plantYears));
            this.projectYears = Collections.unmodifiableList(new ArrayList<Integer>(projectYears));
            this.source = source;
        }

        public boolean beforeEffective(YearMonth period) {
            YearMonth ym = period != null ? period : YearMonth.now();
            return ym.isBefore(effectiveFrom);
        }
    }
}
