package com.poi.macroinject;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 读取 classpath 上的宏目录。开发者上架新宏时改 catalog.json 并放入对应 bin。
 */
public final class MacroInjectCatalog {

    static final String CATALOG_RESOURCE = "/macroinject/catalog.json";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MacroInjectCatalog() {
    }

    public static List<MacroInjectPack> listPacks() {
        return Collections.unmodifiableList(new ArrayList<>(load().values()));
    }

    public static List<Map<String, Object>> listPublicPacks() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (MacroInjectPack pack : listPacks()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", pack.getId());
            row.put("title", pack.getTitle());
            row.put("summary", pack.getSummary());
            row.put("runHint", pack.getRunHint());
            row.put("replaceWarning", pack.getReplaceWarning());
            row.put("rev", revisionOf(pack));
            out.add(row);
        }
        return out;
    }

    public static MacroInjectPack requirePack(String packId) {
        String id = packId == null ? "" : packId.trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("请选择要注入的宏");
        }
        MacroInjectPack pack = load().get(id);
        if (pack == null) {
            throw new IllegalArgumentException("没有这个宏");
        }
        return pack;
    }

    /** 源码优先，没有源码就用 bin。宏执行时拿这个号和服务器对比。 */
    public static String revisionOf(MacroInjectPack pack) {
        if (pack == null) {
            return "";
        }
        byte[] bytes;
        if (pack.hasSource()) {
            bytes = readResource(pack.getSourceResource(), "缺少宏源码 " + pack.getSourceResource());
        } else {
            bytes = readResource(pack.getBinResource(), "缺少宏资源 " + pack.getBinResource());
        }
        return sha256Hex(bytes);
    }

    public static String sha256Hex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (int i = 0; i < dig.length; i++) {
                sb.append(Character.forDigit((dig[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(dig[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            return "";
        }
    }

    public static byte[] readResource(String resourcePath, String missingMessage) {
        String path = resourcePath == null ? "" : resourcePath.trim();
        if (path.isEmpty()) {
            throw new IllegalStateException(missingMessage);
        }
        String classpath = path.startsWith("/") ? path : "/" + path;
        InputStream in = MacroInjectCatalog.class.getResourceAsStream(classpath);
        if (in == null) {
            throw new IllegalStateException(missingMessage);
        }
        try {
            return readAll(in);
        } catch (IOException e) {
            throw new IllegalStateException(missingMessage, e);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private static Map<String, MacroInjectPack> load() {
        InputStream in = MacroInjectCatalog.class.getResourceAsStream(CATALOG_RESOURCE);
        if (in == null) {
            throw new IllegalStateException("缺少宏目录 macroinject/catalog.json");
        }
        try {
            JsonNode root = MAPPER.readTree(in);
            JsonNode packs = root == null ? null : root.get("packs");
            Map<String, MacroInjectPack> map = new LinkedHashMap<>();
            if (packs == null || !packs.isArray()) {
                return map;
            }
            for (JsonNode node : packs) {
                if (node == null || !node.isObject()) {
                    continue;
                }
                String id = text(node, "id");
                if (id.isEmpty() || map.containsKey(id)) {
                    continue;
                }
                map.put(id, new MacroInjectPack(
                        id,
                        text(node, "title"),
                        text(node, "summary"),
                        text(node, "runHint"),
                        text(node, "replaceWarning"),
                        text(node, "bin"),
                        text(node, "source"),
                        text(node, "customUi"),
                        text(node, "customUiTabId")
                ));
            }
            return map;
        } catch (IOException e) {
            throw new IllegalStateException("宏目录无法读取", e);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                bos.write(buf, 0, n);
            }
        }
        return bos.toByteArray();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.asText("").trim();
    }
}
