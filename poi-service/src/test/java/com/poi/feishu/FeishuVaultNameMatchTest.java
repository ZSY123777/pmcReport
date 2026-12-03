package com.poi.feishu;

import com.poi.entity.FileVaultUser;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FeishuVaultNameMatchTest {

    @Test
    void canonicalName_stripsCollisionSuffix() {
        assertEquals("赖金荣", FeishuVaultNameMatch.canonicalName("赖金荣#95b9d8"));
        assertEquals("赖金荣", FeishuVaultNameMatch.canonicalName("赖金荣"));
        assertEquals("Tom", FeishuVaultNameMatch.canonicalName("Tom#abcd12"));
        assertEquals("A#B", FeishuVaultNameMatch.canonicalName("A#B")); // 非 hex 后缀保留
        assertEquals("", FeishuVaultNameMatch.canonicalName("  "));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("★ 李敏"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("★李敏"));
        assertEquals("胡耀", FeishuVaultNameMatch.canonicalName("★ 胡耀"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("★ 李敏#95b9d8"));
    }

    @Test
    void canonicalName_stripsLeadingStarMarkers() {
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("★李敏"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("☆李敏"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("*李敏"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("＊李敏"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("  ★ 李敏 "));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("李敏★"));
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("★李敏#95b9d8"));
        // ⭐ 带变体选择符 U+FE0F
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("\u2B50\uFE0F李敏"));
    }

    @Test
    void canonicalName_keepsInnerAndPunctuationOfName() {
        assertEquals("李敏", FeishuVaultNameMatch.canonicalName("李敏"));
        assertEquals("李(敏)", FeishuVaultNameMatch.canonicalName("李(敏)"));
        assertEquals("Tom-Lee", FeishuVaultNameMatch.canonicalName("Tom-Lee"));
        // 全是符号时不抹成空
        assertEquals("★", FeishuVaultNameMatch.canonicalName("★"));
    }

    @Test
    void pickBest_prefersCleanNameOverHashSuffix() {
        FileVaultUser hashed = user(2L, "赖金荣#95b9d8");
        FileVaultUser clean = user(9L, "赖金荣");
        FileVaultUser picked = FeishuVaultNameMatch.pickBest(Arrays.asList(hashed, clean), "赖金荣");
        assertEquals("赖金荣", picked.getUsername());
        assertEquals(9L, picked.getId());
    }

    @Test
    void pickBest_sameFamilyUsesSmallestId() {
        FileVaultUser a = user(3L, "赖金荣#aaaaaa");
        FileVaultUser b = user(1L, "赖金荣#95b9d8");
        FileVaultUser picked = FeishuVaultNameMatch.pickBest(Arrays.asList(a, b), "赖金荣");
        assertEquals(1L, picked.getId());
    }

    @Test
    void pickBest_skipsDisabled() {
        FileVaultUser disabled = user(1L, "赖金荣");
        disabled.setEnabled(false);
        FileVaultUser hashed = user(2L, "赖金荣#95b9d8");
        FileVaultUser picked = FeishuVaultNameMatch.pickBest(Arrays.asList(disabled, hashed), "赖金荣");
        assertEquals("赖金荣#95b9d8", picked.getUsername());
    }

    @Test
    void pickBest_empty() {
        assertNull(FeishuVaultNameMatch.pickBest(Collections.emptyList(), "赖金荣"));
        assertNull(FeishuVaultNameMatch.pickBest((List<FileVaultUser>) null, "赖金荣"));
    }

    @Test
    void preferCanonical_keepsCleanNameWithoutMapper() {
        FileVaultUser clean = user(3L, "赖金荣");
        assertEquals(clean, FeishuVaultNameMatch.preferCanonicalAccount(null, clean, "赖金荣"));
        assertEquals("赖金荣", FeishuVaultNameMatch.preferCanonicalAccount(null, clean, null).getUsername());
    }

    private static FileVaultUser user(Long id, String name) {
        FileVaultUser u = new FileVaultUser();
        u.setId(id);
        u.setUsername(name);
        u.setEnabled(true);
        return u;
    }
}
