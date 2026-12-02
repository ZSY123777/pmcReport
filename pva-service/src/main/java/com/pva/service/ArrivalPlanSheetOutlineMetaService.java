package com.pva.service;

import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 从 xlsx 读取行/列大纲层级（与 budget/viewer-sheet.js 同源），供在线页用 API 折叠列，
 * 绕过 ONLYOFFICE 7.5 对 Excel 自带列分组 +/- 点击无响应的问题。
 */
@Service
public class ArrivalPlanSheetOutlineMetaService {

    private static final Pattern COL_TAG = Pattern.compile("<(?:[\\w-]+:)?col\\b([^>]*)/?>");
    private static final Pattern ROW_OPEN = Pattern.compile("<(?:[\\w-]+:)?row\\b([^>]*)>");
    private static final Pattern INT_ATTR = Pattern.compile("\\b([a-zA-Z]+)=\"([^\"]*)\"");

    public Map<String, SheetOutline> parseAll(byte[] xlsx) throws IOException {
        Map<String, String> sheetFiles = readSheetFileMap(xlsx);
        Map<String, SheetOutline> out = new LinkedHashMap<String, SheetOutline>();
        byte[] buf = new byte[65536];
        Map<String, String> xmlByFile = new LinkedHashMap<String, String>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                    continue;
                }
                ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    tmp.write(buf, 0, n);
                }
                xmlByFile.put(name, new String(tmp.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        for (Map.Entry<String, String> e : sheetFiles.entrySet()) {
            String xml = xmlByFile.get(e.getValue());
            if (xml == null) {
                continue;
            }
            SheetOutline so = parseSheetXml(xml);
            if (so.maxColLevel > 0 || so.maxRowLevel > 0) {
                out.put(e.getKey(), so);
            }
        }
        return out;
    }

    static SheetOutline parseSheetXml(String xml) {
        SheetOutline so = new SheetOutline();
        so.summaryBelow = !xml.contains("summaryBelow=\"0\"");
        so.summaryRight = !xml.contains("summaryRight=\"0\"");

        int maxCol = 0;
        Matcher cm = COL_TAG.matcher(xml);
        while (cm.find()) {
            Map<String, String> attrs = attrs(cm.group(1));
            int min = intAttr(attrs, "min", 0);
            int max = intAttr(attrs, "max", 0);
            if (min <= 0 || max <= 0) {
                continue;
            }
            int level = intAttr(attrs, "outlineLevel", 0);
            for (int c = min; c <= max; c++) {
                while (so.colLevel.size() < c) {
                    so.colLevel.add(0);
                }
                so.colLevel.set(c - 1, level);
                if (level > maxCol) {
                    maxCol = level;
                }
            }
        }
        so.maxColLevel = maxCol;

        int maxRow = 0;
        Matcher rm = ROW_OPEN.matcher(xml);
        while (rm.find()) {
            Map<String, String> attrs = attrs(rm.group(1));
            int r = intAttr(attrs, "r", 0);
            if (r <= 0) {
                continue;
            }
            int level = intAttr(attrs, "outlineLevel", 0);
            while (so.rowLevel.size() < r) {
                so.rowLevel.add(0);
            }
            so.rowLevel.set(r - 1, level);
            if (level > maxRow) {
                maxRow = level;
            }
        }
        so.maxRowLevel = maxRow;
        return so;
    }

    private static Map<String, String> attrs(String spec) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        Matcher mch = INT_ATTR.matcher(spec);
        while (mch.find()) {
            m.put(mch.group(1), mch.group(2));
        }
        return m;
    }

    private static int intAttr(Map<String, String> attrs, String name, int def) {
        String v = attrs.get(name);
        if (v == null || v.isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** 与前端 viewer-sheet.js 一致的结构。 */
    public static final class SheetOutline {
        public int maxColLevel;
        public int maxRowLevel;
        public boolean summaryRight = true;
        public boolean summaryBelow = true;
        public List<Integer> colLevel = new ArrayList<Integer>();
        public List<Integer> rowLevel = new ArrayList<Integer>();
    }

    private Map<String, String> readSheetFileMap(byte[] xlsx) throws IOException {
        String workbook = null;
        String rels = null;
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (!"xl/workbook.xml".equals(name) && !"xl/_rels/workbook.xml.rels".equals(name)) {
                    continue;
                }
                ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    tmp.write(buf, 0, n);
                }
                String s = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                if ("xl/workbook.xml".equals(name)) {
                    workbook = s;
                } else {
                    rels = s;
                }
            }
        }
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (workbook == null || rels == null) {
            return out;
        }
        Map<String, String> targetById = new LinkedHashMap<String, String>();
        int idx = 0;
        while (true) {
            int s = rels.indexOf("<Relationship", idx);
            if (s < 0) {
                break;
            }
            int e = rels.indexOf("/>", s);
            if (e < 0) {
                break;
            }
            String chunk = rels.substring(s, e);
            String id = attr(chunk, "Id");
            String target = attr(chunk, "Target");
            if (id != null && target != null && target.contains("worksheets/")) {
                targetById.put(id, "xl/" + target.replaceFirst("^\\.\\./", ""));
            }
            idx = e + 2;
        }
        idx = 0;
        while (true) {
            int s = workbook.indexOf("<sheet ", idx);
            if (s < 0) {
                break;
            }
            int e = workbook.indexOf("/>", s);
            if (e < 0) {
                break;
            }
            String chunk = workbook.substring(s, e);
            String name = attr(chunk, "name");
            String rid = attr(chunk, "r:id");
            if (name != null && rid != null) {
                String file = targetById.get(rid);
                if (file != null) {
                    out.put(name, file);
                }
            }
            idx = e + 2;
        }
        return out;
    }

    private static String attr(String chunk, String key) {
        String token = key + "=\"";
        int p = chunk.indexOf(token);
        if (p < 0) {
            return null;
        }
        int q = p + token.length();
        int e = chunk.indexOf('"', q);
        if (e < 0) {
            return null;
        }
        return chunk.substring(q, e);
    }
}