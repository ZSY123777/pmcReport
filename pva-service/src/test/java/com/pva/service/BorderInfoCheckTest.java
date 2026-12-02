package com.pva.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** ASCII-only: verify config.borderInfo actually reaches the JSON. */
class BorderInfoCheckTest {

    @org.junit.jupiter.api.Test
    void check() throws Exception {
        Path dir = Paths.get("data/arrival-plan-archive");
        assumeTrue(Files.isDirectory(dir), "no dir");
        Path newest;
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            newest = s.filter(p -> p.toString().endsWith(".xlsx"))
                    .max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .orElse(null);
        }
        assumeTrue(newest != null, "no xlsx");
        byte[] data = Files.readAllBytes(newest);

        String json = ArrivalPlanSheetJsonBuilder.buildJson(
                data, "RD瓶颈（汇总)", 100, null, true);

        ObjectMapper m = new ObjectMapper();
        JsonNode root = m.readTree(json);
        JsonNode cfg = root.path("config");
        JsonNode bi = cfg.path("borderInfo");

        System.out.println("HAS_BORDERINFO=" + (bi.isArray() && bi.size() > 0));
        System.out.println("BORDERINFO_COUNT=" + bi.size());

        if (bi.isArray() && bi.size() > 0) {
            int allCnt = 0, sideCnt = 0;
            for (JsonNode n : bi) {
                String bt = n.path("borderType").asText("");
                if ("border-all".equals(bt)) allCnt++;
                else sideCnt++;
            }
            System.out.println("BORDER_ALL=" + allCnt);
            System.out.println("BORDER_SIDE=" + sideCnt);
            System.out.println("SAMPLE=" + bi.get(0).toString());
        }

        // 字体颜色：检查有多少单元格带 fc
        JsonNode cells = root.path("celldata");
        int withFc = 0, withBg = 0, withBd = 0;
        for (JsonNode c : cells) {
            JsonNode v = c.path("v");
            if (v.has("fc")) withFc++;
            if (v.has("bg")) withBg++;
            if (v.has("bd")) withBd++;
        }
        System.out.println("CELLS=" + cells.size());
        System.out.println("WITH_FC=" + withFc);
        System.out.println("WITH_BG=" + withBg);
        System.out.println("WITH_BD=" + withBd);
    }
}