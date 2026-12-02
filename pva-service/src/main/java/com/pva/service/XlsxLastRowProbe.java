package com.pva.service;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 只扫 xlsx 里一张表的行号，判断有没有新增行。
 *
 * <p>不打开 POI。保存校验如果先 {@code new XSSFWorkbook}，大表要先解析整份样式，
 * 用户会在「正在校验」上停很久。这里流式读 sheet XML，只看最后一行有没有值。</p>
 */
public final class XlsxLastRowProbe {

    private XlsxLastRowProbe() {
    }

    /**
     * @return 最后一个有值或公式的行（1-based）。找不到表或读失败返回 -1
     */
    public static int lastContentRow(byte[] xlsx, String sheetName) {
        if (xlsx == null || xlsx.length < 4 || sheetName == null || sheetName.trim().isEmpty()) {
            return -1;
        }
        try {
            String path = resolveSheetPath(xlsx, sheetName.trim());
            if (path == null || path.isEmpty()) {
                return -1;
            }
            return scanSheet(xlsx, path);
        } catch (Exception e) {
            return -1;
        }
    }

    private static String resolveSheetPath(byte[] xlsx, String sheetName) throws Exception {
        byte[] workbook = null;
        byte[] rels = null;
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = normalize(entry.getName());
                if ("xl/workbook.xml".equals(name)) {
                    workbook = readSmall(zin);
                } else if ("xl/_rels/workbook.xml.rels".equals(name)) {
                    rels = readSmall(zin);
                }
                zin.closeEntry();
                if (workbook != null && rels != null) {
                    break;
                }
            }
        }
        if (workbook == null || rels == null) {
            return null;
        }
        String rid = sheetRid(workbook, sheetName);
        if (rid == null) {
            return null;
        }
        String target = relTarget(rels, rid);
        if (target == null || target.isEmpty()) {
            return null;
        }
        target = target.replace('\\', '/');
        if (target.startsWith("/")) {
            target = target.substring(1);
        }
        if (!target.startsWith("xl/")) {
            target = "xl/" + target;
        }
        return target;
    }

    private static String sheetRid(byte[] workbookXml, String sheetName) throws Exception {
        XMLStreamReader reader = xmlReader(new ByteArrayInputStream(workbookXml));
        try {
            while (reader.hasNext()) {
                if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                if (!"sheet".equals(reader.getLocalName())) {
                    continue;
                }
                String name = reader.getAttributeValue(null, "name");
                if (name != null && sheetName.equals(name.trim())) {
                    return ridOf(reader);
                }
            }
        } finally {
            reader.close();
        }
        return null;
    }

    private static String ridOf(XMLStreamReader reader) {
        String id = reader.getAttributeValue(null, "id");
        if (id != null && !id.isEmpty()) {
            return id;
        }
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            String local = reader.getAttributeLocalName(i);
            if ("id".equals(local)) {
                return reader.getAttributeValue(i);
            }
        }
        return null;
    }

    private static String relTarget(byte[] relsXml, String rid) throws Exception {
        XMLStreamReader reader = xmlReader(new ByteArrayInputStream(relsXml));
        try {
            while (reader.hasNext()) {
                if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                if (!"Relationship".equals(reader.getLocalName())) {
                    continue;
                }
                String id = reader.getAttributeValue(null, "Id");
                if (rid.equals(id)) {
                    return reader.getAttributeValue(null, "Target");
                }
            }
        } finally {
            reader.close();
        }
        return null;
    }

    /** 有真实内容的行号（1-based）。空 hidden 行不算。 */
    public static java.util.Set<Integer> contentRows(byte[] xlsx, String sheetName) {
        java.util.Set<Integer> rows = new java.util.LinkedHashSet<Integer>();
        if (xlsx == null || xlsx.length < 4 || sheetName == null || sheetName.trim().isEmpty()) {
            return rows;
        }
        try {
            String path = resolveSheetPath(xlsx, sheetName.trim());
            if (path == null) {
                return rows;
            }
            collectContentRows(xlsx, path, rows);
        } catch (Exception e) {
            return rows;
        }
        return rows;
    }

    private static void collectContentRows(byte[] xlsx, String sheetPath,
                                           java.util.Set<Integer> rows) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (!sheetPath.equals(normalize(entry.getName()))) {
                    zin.closeEntry();
                    continue;
                }
                XMLStreamReader reader = xmlReader(zin);
                try {
                    int current = 0;
                    boolean content = false;
                    boolean inRow = false;
                    boolean inValue = false;
                    StringBuilder value = new StringBuilder();
                    while (reader.hasNext()) {
                        int ev = reader.next();
                        if (ev == XMLStreamConstants.START_ELEMENT) {
                            String local = reader.getLocalName();
                            if ("row".equals(local)) {
                                inRow = true;
                                content = false;
                                current = parseRow(reader.getAttributeValue(null, "r"), current);
                            } else if (inRow && "v".equals(local)) {
                                inValue = true;
                                value.setLength(0);
                            } else if (inRow && "is".equals(local)) {
                                content = true;
                            } else if (inRow && "f".equals(local)) {
                                String t = reader.getAttributeValue(null, "t");
                                if (!"shared".equals(t) || reader.getAttributeValue(null, "ref") != null) {
                                    content = true;
                                }
                            }
                        } else if (ev == XMLStreamConstants.CHARACTERS || ev == XMLStreamConstants.CDATA) {
                            if (inValue) {
                                value.append(reader.getText());
                            }
                        } else if (ev == XMLStreamConstants.END_ELEMENT) {
                            String local = reader.getLocalName();
                            if ("v".equals(local)) {
                                if (value.toString().trim().length() > 0) {
                                    content = true;
                                }
                                inValue = false;
                            } else if ("row".equals(local)) {
                                if (content && current > 0) {
                                    rows.add(Integer.valueOf(current));
                                }
                                inRow = false;
                            }
                        }
                    }
                } finally {
                    reader.close();
                }
                return;
            }
        }
    }

    private static int scanSheet(byte[] xlsx, String sheetPath) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = normalize(entry.getName());
                if (!sheetPath.equals(name)) {
                    zin.closeEntry();
                    continue;
                }
                XMLStreamReader reader = xmlReader(zin);
                try {
                    int max = 0;
                    int current = 0;
                    boolean content = false;
                    boolean inRow = false;
                    while (reader.hasNext()) {
                        int ev = reader.next();
                        if (ev == XMLStreamConstants.START_ELEMENT) {
                            String local = reader.getLocalName();
                            if ("row".equals(local)) {
                                inRow = true;
                                content = false;
                                current = parseRow(reader.getAttributeValue(null, "r"), current);
                            } else if (inRow && ("v".equals(local) || "f".equals(local) || "is".equals(local))) {
                                content = true;
                            }
                        } else if (ev == XMLStreamConstants.END_ELEMENT && "row".equals(reader.getLocalName())) {
                            if (content && current > max) {
                                max = current;
                            }
                            inRow = false;
                        }
                    }
                    return max > 0 ? max : -1;
                } finally {
                    reader.close();
                }
            }
        }
        return -1;
    }

    private static int parseRow(String raw, int previous) {
        if (raw == null || raw.isEmpty()) {
            return previous + 1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return previous + 1;
        }
    }

    private static XMLStreamReader xmlReader(InputStream in) throws Exception {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(in);
    }

    private static String normalize(String name) {
        return name == null ? "" : name.replace('\\', '/');
    }

    private static byte[] readSmall(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        int total = 0;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > 2_000_000) {
                break;
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
