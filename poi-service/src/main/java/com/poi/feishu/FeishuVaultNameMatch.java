package com.poi.feishu;

import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultUserMapper;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 飞书姓名 ↔ 系统用户（file_vault_user.username）对齐。
 * <p>
 * 规则：飞书姓名与系统登录名一致则视为同一人。比较前去掉姓名前的 {@code ★}，
 * 以及历史撞名后缀 {@code #十六进制}。
 * <b>绝不</b>因飞书登录新建孤立账号。
 * </p>
 */
public final class FeishuVaultNameMatch {

    /** 历史撞名后缀：赖金荣#95b9d8 */
    private static final Pattern COLLISION_SUFFIX = Pattern.compile("#[0-9a-fA-F]{4,12}$");
    /** 飞书通讯录姓名前的标记，如「★ 李敏」与系统账号「李敏」是同一人。 */
    private static final Pattern LEADING_STAR = Pattern.compile("^[★☆]+[\\s\\u3000]*");

    private FeishuVaultNameMatch() {
    }

    /** 去掉首尾空白、姓名前的 {@code ★}，以及末尾 {@code #hex} 冲突后缀。 */
    public static String canonicalName(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String t = raw.trim().replace('\u3000', ' ').trim();
        t = LEADING_STAR.matcher(t).replaceFirst("").trim();
        return COLLISION_SUFFIX.matcher(t).replaceFirst("").trim();
    }

    /**
     * 按飞书姓名找系统用户：精确 → 忽略大小写 → 去掉 ★ 和 #hex 后的本名。
     * 多名命中时优先无后缀的本名、再按 id 升序。
     */
    public static FileVaultUser findVaultUserByFeishuName(FileVaultUserMapper mapper, String feishuName) {
        if (mapper == null || !StringUtils.hasText(feishuName)) {
            return null;
        }
        String raw = feishuName.trim();
        String canon = canonicalName(raw);
        if (!StringUtils.hasText(canon)) {
            return null;
        }

        FileVaultUser hit = mapper.selectByUsername(raw);
        if (hit != null) {
            return hit;
        }
        hit = mapper.selectByUsernameIgnoreCase(raw);
        if (hit != null) {
            return hit;
        }
        if (!canon.equals(raw)) {
            hit = mapper.selectByUsername(canon);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsernameIgnoreCase(canon);
            if (hit != null) {
                return hit;
            }
        }

        List<FileVaultUser> cands = mapper.selectByUsernameOrCollisionSuffix(canon);
        return pickBest(cands, canon);
    }

    static FileVaultUser pickBest(List<FileVaultUser> candidates, String canon) {
        if (candidates == null || candidates.isEmpty() || !StringUtils.hasText(canon)) {
            return null;
        }
        String want = canon.trim();
        String wantLower = want.toLowerCase(Locale.ROOT);
        List<FileVaultUser> enabled = new ArrayList<>();
        for (FileVaultUser u : candidates) {
            if (u == null || !StringUtils.hasText(u.getUsername())) {
                continue;
            }
            if (Boolean.FALSE.equals(u.getEnabled())) {
                continue;
            }
            String base = canonicalName(u.getUsername());
            if (!want.equalsIgnoreCase(base)) {
                continue;
            }
            enabled.add(u);
        }
        if (enabled.isEmpty()) {
            return null;
        }
        enabled.sort(Comparator
                .comparingInt((FileVaultUser u) -> scoreName(u.getUsername(), want, wantLower))
                .thenComparing(u -> u.getId() == null ? Long.MAX_VALUE : u.getId()));
        return enabled.get(0);
    }

    /** 越小越优先：0=本名精确，1=本名忽略大小写，2=带 # 后缀的同族名 */
    static int scoreName(String username, String want, String wantLower) {
        String u = username == null ? "" : username.trim();
        if (want.equals(u)) {
            return 0;
        }
        if (wantLower.equals(u.toLowerCase(Locale.ROOT))) {
            return 1;
        }
        return 2;
    }

    /**
     * 若当前命中的是历史 {@code 姓名#hex}，且库中存在同族本名账号，则升级到本名。
     * 用于纠正「飞书档案误绑重复号」后仍按 vault_user_id 锁死的情况。
     */
    public static FileVaultUser preferCanonicalAccount(
            FileVaultUserMapper mapper, FileVaultUser current, String feishuNameHint) {
        if (current == null || mapper == null) {
            return current;
        }
        String hint = StringUtils.hasText(feishuNameHint) ? feishuNameHint.trim() : current.getUsername();
        String canon = canonicalName(hint);
        if (!StringUtils.hasText(canon)) {
            canon = canonicalName(current.getUsername());
        }
        if (!StringUtils.hasText(canon)) {
            return current;
        }
        // 当前已是本名则无需升级
        if (canon.equalsIgnoreCase(current.getUsername() == null ? "" : current.getUsername().trim())) {
            return current;
        }
        FileVaultUser preferred = findVaultUserByFeishuName(mapper, canon);
        if (preferred == null || preferred.getId() == null) {
            return current;
        }
        if (preferred.getId().equals(current.getId())) {
            return current;
        }
        String wantLower = canon.toLowerCase(Locale.ROOT);
        int curScore = scoreName(current.getUsername(), canon, wantLower);
        int prefScore = scoreName(preferred.getUsername(), canon, wantLower);
        if (prefScore < curScore) {
            return preferred;
        }
        return current;
    }
}
