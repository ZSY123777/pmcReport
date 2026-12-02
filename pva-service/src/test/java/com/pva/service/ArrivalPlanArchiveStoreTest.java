package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 存档库：上传落盘、生成索引、按人下发裁剪后的字节、权限判断。 */
class ArrivalPlanArchiveStoreTest {

    private static byte[] xlsx() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("到料计划");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            String[] owners = {"张三", "李四", "张三"};
            for (int i = 0; i < owners.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("P" + i);
                row.createCell(1).setCellValue("到料计划");
                row.createCell(2).setCellValue(owners[i]);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static ArrivalPlanArchiveStore newStore(Path dir) {
        ArrivalPlanArchiveStore store = new ArrivalPlanArchiveStore();
        ReflectionTestUtils.setField(store, "directory", dir.toString());
        ReflectionTestUtils.setField(store, "maxSizeMb", 50);
        return store;
    }

    @Test
    void save_archivesFileAndRecordsOwners() throws Exception {
        Path dir = Files.createTempDirectory("apa-store-");
        ArrivalPlanArchiveStore store = newStore(dir);
        MockMultipartFile file = new MockMultipartFile(
                "file", "到料计划.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx());

        Map<String, Object> item = store.save(file, "王月娟");
        assertNotNull(item.get("id"));
        assertEquals("到料计划.xlsx", item.get("fileName"));
        assertEquals("王月娟", item.get("uploadedBy"));
        assertEquals(2, ((List<?>) item.get("owners")).size(), "应识别到 2 位采购");
        assertEquals(1, store.list().size());

        // 原文件必须原样保存（字节一致），样式才不会丢
        byte[] saved = Files.readAllBytes(dir.resolve(item.get("id") + ".xlsx"));
        assertEquals(xlsx().length, saved.length);
    }

    @Test
    void readForViewer_hidesOthersRowsButKeepsStyles() throws Exception {
        Path dir = Files.createTempDirectory("apa-store-");
        ArrivalPlanArchiveStore store = newStore(dir);
        Map<String, Object> item = store.save(new MockMultipartFile(
                "file", "到料计划.xlsx", "application/octet-stream", xlsx()), "王月娟");
        String id = String.valueOf(item.get("id"));

        // 普通采购：只看到自己的行
        byte[] forBuyer = store.readForViewer(id, "张三", false).getData();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(forBuyer))) {
            Sheet sheet = wb.getSheetAt(0);
            assertFalse(sheet.getRow(1).getZeroHeight(), "张三的行应可见");
            assertTrue(sheet.getRow(2).getZeroHeight(), "李四的行应隐藏");
            assertFalse(sheet.getRow(3).getZeroHeight(), "张三的行应可见");
        }

        // 管理员：原文件不动
        byte[] forAdmin = store.readForViewer(id, "赵永晓", true).getData();
        assertEquals(xlsx().length, forAdmin.length);
    }

    @Test
    void canView_onlyUploaderAdminOrListedOwners() throws Exception {
        Path dir = Files.createTempDirectory("apa-store-");
        ArrivalPlanArchiveStore store = newStore(dir);
        Map<String, Object> item = store.save(new MockMultipartFile(
                "file", "到料计划.xlsx", "application/octet-stream", xlsx()), "王月娟");
        Map<String, Object> raw = store.findRaw(String.valueOf(item.get("id")));

        assertTrue(ArrivalPlanArchiveStore.canView(raw, "王月娟", false), "上传人可见");
        assertTrue(ArrivalPlanArchiveStore.canView(raw, "张三", false), "名单内采购可见");
        assertTrue(ArrivalPlanArchiveStore.canView(raw, "任意人", true), "管理员可见");
        assertFalse(ArrivalPlanArchiveStore.canView(raw, "王五", false), "名单外不可见");
    }

    @Test
    void delete_removesIndexAndFile() throws Exception {
        Path dir = Files.createTempDirectory("apa-store-");
        ArrivalPlanArchiveStore store = newStore(dir);
        Map<String, Object> item = store.save(new MockMultipartFile(
                "file", "到料计划.xlsx", "application/octet-stream", xlsx()), "王月娟");
        String id = String.valueOf(item.get("id"));

        store.delete(id);
        assertEquals(0, store.list().size());
        assertFalse(Files.exists(dir.resolve(id + ".xlsx")));
    }
}