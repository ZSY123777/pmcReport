package com.pva.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 版本备份与回退：保存必须留备份，备份必须能被读回来。
 *
 * <p>这是「写坏了能救回来」的底线保障。之前 {@code replaceArchive} 会
 * 无条件把备份清空（keep-versions=0），导致写坏后无路可退 —— 本测试锁住行为。</p>
 */
class ArrivalPlanVersionBackupTest {

    static {
        // 与 PvaServiceApplication 的 static 块保持一致。
        // 生产的真实 xlsx 压缩比很高，POI 默认会报 "Zip bomb detected!"；
        // 单测环境不跑 Spring 启动类，必须自己设置，否则读真实文件会失败。
        org.apache.poi.openxml4j.util.ZipSecureFile.setMinInflateRatio(0.001);
        org.apache.poi.util.IOUtils.setByteArrayMaxOverride(Integer.MAX_VALUE);
    }

    private static ArrivalPlanSheetCacheStore storeWith(Path dir) throws Exception {
        ArrivalPlanSheetCacheStore s = new ArrivalPlanSheetCacheStore();
        java.lang.reflect.Field f = ArrivalPlanSheetCacheStore.class.getDeclaredField("directory");
        f.setAccessible(true);
        f.set(s, dir.toString());
        return s;
    }

    @Test
    void replace_keepsBackupThatCanBeRestored(@TempDir Path dir) throws Exception {
        ArrivalPlanSheetCacheStore store = storeWith(dir);
        String id = "abc123";
        byte[] v1 = "OLD-CONTENT".getBytes("UTF-8");

        // 造出主文件（模拟上传后的状态）
        Files.write(dir.resolve(id + ".xlsx"), v1);

        // 保存一次：主文件变成 v2
        byte[] v2 = "NEW-CONTENT".getBytes("UTF-8");
        String backup = store.replaceArchive(id, v2);

        assertNotNull(backup, "必须产生备份文件名");
        assertFalse(backup.isEmpty(), "备份名不能为空 —— 否则没有回退能力");
        assertArrayEquals(v2, Files.readAllBytes(dir.resolve(id + ".xlsx")),
                "主文件应已是新内容");

        // 备份列表里应该能看到它
        List<String> versions = store.listVersions(id);
        assertTrue(versions.contains(backup), "备份列表应包含刚生成的备份");

        // 关键：把旧内容读回来（这就是「回退」）
        byte[] readBack = store.readVersion(id, backup);
        assertNotNull(readBack, "必须能读回备份内容");
        assertArrayEquals(v1, readBack, "读回的应该是覆盖前的旧内容");
    }

    @Test
    void readVersion_rejectsPathTraversal(@TempDir Path dir) throws Exception {
        ArrivalPlanSheetCacheStore store = storeWith(dir);
        String id = "abc123";
        Files.write(dir.resolve(id + ".xlsx"), "X".getBytes("UTF-8"));

        assertNull(store.readVersion(id, "../../etc/passwd"), "路径穿越必须拒绝");
        assertNull(store.readVersion(id, "..\\..\\secret.xlsx"), "反斜杠穿越必须拒绝");
        assertNull(store.readVersion(id, "other-id__20260101-000000.xlsx"),
                "不能读别的存档的备份");
        assertNull(store.readVersion(id, "abc123__notxlsx.txt"), "非 xlsx 必须拒绝");
    }

    @Test
    void deleteArchive_clearsBackupsOnlyWhenExplicitlyDeleting(@TempDir Path dir) throws Exception {
        ArrivalPlanSheetCacheStore store = storeWith(dir);
        String id = "abc123";
        Files.write(dir.resolve(id + ".xlsx"), "OLD".getBytes("UTF-8"));
        String backup = store.replaceArchive(id, "NEW".getBytes("UTF-8"));
        assertNotNull(store.readVersion(id, backup), "保存后备份应存在");

        // 保存流程会调 dropArchive —— 它不能顺手删掉备份
        store.dropArchive(id);
        assertNotNull(store.readVersion(id, backup),
                "dropArchive 不能删版本备份，否则保存一次就失去回退能力");

        // 只有明确删除存档时才清备份
        store.dropVersionsOnArchiveDelete(id);
        assertNull(store.readVersion(id, backup), "明确删除存档后备份应清空");
    }
}