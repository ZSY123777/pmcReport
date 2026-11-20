package com.pva.portal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 人才盘点 PPT 落盘 / 列表 / 预览 / 删除 / 上限清理。
 * 用临时目录，不碰 data/。
 */
class TalentPptStoreTest {

    @TempDir
    Path tempDir;

    private TalentPptStore store;

    @BeforeEach
    void setUp() {
        store = new TalentPptStore();
        ReflectionTestUtils.setField(store, "directory", tempDir.toString());
        ReflectionTestUtils.setField(store, "maxSizeMb", 5);
    }

    /** 最小合法 OOXML 头：只要 PK 开头就能过校验 */
    private static MockMultipartFile pptx(String name, String body) {
        byte[] bytes = ("PK\u0003\u0004" + body).getBytes(StandardCharsets.UTF_8);
        return new MockMultipartFile("file", name,
                "application/vnd.openxmlformats-officedocument.presentationml.presentation", bytes);
    }

    @Test
    void saveThenListThenReadThenDelete() throws Exception {
        assertTrue(store.list().isEmpty(), "初始应为空");

        Map<String, Object> saved = store.save(pptx("2026Q4人才盘点.pptx", "slide-1"), "赵永晓");
        String id = String.valueOf(saved.get("id"));
        assertEquals(32, id.length());
        assertEquals("2026Q4人才盘点.pptx", saved.get("fileName"));
        assertEquals("赵永晓", saved.get("uploadedBy"));

        List<Map<String, Object>> list = store.list();
        assertEquals(1, list.size());
        assertEquals(id, list.get(0).get("id"));

        TalentPptStore.PptFile file = store.read(id);
        assertEquals("2026Q4人才盘点.pptx", file.getFileName());
        assertEquals("PK\u0003\u0004slide-1", new String(file.getData(), StandardCharsets.UTF_8));

        assertEquals("2026Q4人才盘点.pptx", store.delete(id));
        assertTrue(store.list().isEmpty(), "删除后列表应为空");
        assertThrows(FileNotFoundException.class, () -> store.read(id));
        assertFalse(Files.exists(tempDir.resolve(id + ".pptx")), "物理文件应被删除");
    }

    @Test
    void listKeepsNewestFirst() throws Exception {
        store.save(pptx("old.pptx", "a"), "u1");
        store.save(pptx("new.pptx", "b"), "u2");
        List<Map<String, Object>> list = store.list();
        assertEquals(2, list.size());
        assertEquals("new.pptx", list.get(0).get("fileName"));
        assertEquals("old.pptx", list.get(1).get("fileName"));
    }

    @Test
    void indexSurvivesNewInstance() throws Exception {
        Map<String, Object> saved = store.save(pptx("persist.pptx", "x"), "u1");

        TalentPptStore reopened = new TalentPptStore();
        ReflectionTestUtils.setField(reopened, "directory", tempDir.toString());
        ReflectionTestUtils.setField(reopened, "maxSizeMb", 5);
        assertEquals(1, reopened.list().size());
        assertEquals(saved.get("id"), reopened.list().get(0).get("id"));
    }

    @Test
    void rejectsLegacyPptRenamed() {
        MockMultipartFile fake = new MockMultipartFile("file", "old.pptx",
                "application/vnd.ms-powerpoint", "not-a-zip".getBytes(StandardCharsets.UTF_8));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> store.save(fake, "u1"));
        assertTrue(e.getMessage().contains(".pptx"), e.getMessage());
        assertTrue(store.list().isEmpty());
    }

    @Test
    void rejectsNonPptxExtension() {
        MockMultipartFile doc = pptx("说明.docx", "x");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> store.save(doc, "u1"));
        assertTrue(e.getMessage().contains(".pptx"));
    }

    @Test
    void rejectsOversize() {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 6 * 1024 * 1024; i++) {
            big.append('x');
        }
        MockMultipartFile f = new MockMultipartFile("file", "big.pptx",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                ("PK\u0003\u0004" + big).getBytes(StandardCharsets.UTF_8));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> store.save(f, "u1"));
        assertTrue(e.getMessage().contains("5MB"), e.getMessage());
    }

    @Test
    void rejectsBlankFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.pptx",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation", new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> store.save(empty, "u1"));
    }

    /** 路径穿越：id 只允许 32 位十六进制 */
    @Test
    void rejectsTraversalId() {
        assertThrows(IllegalArgumentException.class, () -> store.read("../../etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> store.delete("../index"));
    }

    /** 超过 30 份时自动清理最旧的，文件也要删掉 */
    @Test
    void trimsOldestBeyondLimit() throws Exception {
        String oldestId = null;
        for (int i = 0; i < 31; i++) {
            Map<String, Object> item = store.save(pptx("ppt-" + i + ".pptx", "s" + i), "u1");
            if (i == 0) {
                oldestId = String.valueOf(item.get("id"));
            }
        }
        List<Map<String, Object>> list = store.list();
        assertEquals(30, list.size(), "只保留最近 30 份");
        assertEquals("ppt-30.pptx", list.get(0).get("fileName"));
        assertFalse(Files.exists(tempDir.resolve(oldestId + ".pptx")), "最旧文件应被清理");
    }

    /** 索引损坏不能把整个功能打挂 */
    @Test
    void brokenIndexTreatedAsEmpty() throws IOException {
        Files.write(tempDir.resolve("index.json"), "{not-json".getBytes(StandardCharsets.UTF_8));
        assertTrue(store.list().isEmpty());
        // 仍能正常写入新文件
        Map<String, Object> saved = store.save(pptx("after-broken.pptx", "x"), "u1");
        assertEquals("after-broken.pptx", saved.get("fileName"));
        assertEquals(1, store.list().size());
    }
}
