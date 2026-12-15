package com.poi.feishu;

import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultUserMapper;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 飞书姓名 ↔ 系统用户（file_vault_user.username）对齐。
 * <p>
 * 规则：飞书姓名与系统登录名一致（或去掉首尾装饰符号如 {@code ★}、去掉历史冲突后缀 {@code #十六进制}
 * 后一致）则视为同一人。首次飞书登录且对不上已有账号时，由 {@link com.poi.service.FileVaultAuthService#provisionVaultUserFromFeishu}
 * 按 {@link #provisionUsernameCandidates} 自动写入系统用户表，供权限矩阵授权。
 * </p>
 */
public final class FeishuVaultNameMatch {

    /** 历史撞名后缀：赖金荣#95b9d8 */
    private static final Pattern COLLISION_SUFFIX = Pattern.compile("#[0-9a-fA-F]{4,12}$");

    private FeishuVaultNameMatch() {
    }

    /**
     * 去掉首尾空白、首尾装饰符号（{@code ★ / ☆ / ✦ / ⭐ / *} 等飞书昵称标记），
     * 并去掉末尾 {@code #hex} 冲突后缀。姓名中间的字符一律不动。
     */
    public static String canonicalName(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String t = raw.trim().replace('\u3000', ' ').trim();
        t = stripEdgeDecorations(t);
        return COLLISION_SUFFIX.matcher(t).replaceFirst("").trim();
    }

    /**
     * 剪掉姓名两端的装饰符号。只剪「符号 / 空白 / 变体选择符」，不剪括号、破折号等
     * 可能属于姓名本身的标点（避免把「李敏(PMC)」剪成「李敏(PMC」这类半截名字）。
     */
    static String stripEdgeDecorations(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        int start = 0;
        int end = text.length();
        while (start < end) {
            int cp = text.codePointAt(start);
            if (!isEdgeDecoration(cp)) {
                break;
            }
            start += Character.charCount(cp);
        }
        while (end > start) {
            int cp = text.codePointBefore(end);
            if (!isEdgeDecoration(cp)) {
                break;
            }
            end -= Character.charCount(cp);
        }
        String out = text.substring(start, end).trim();
        // 整体都是符号时保留原文，别把姓名抹空
        return out.isEmpty() ? text.trim() : out;
    }

    /** 星号类标记 + 空白 + Unicode 符号/变体选择符（⭐ 这类带 FE0F 也能剪干净） */
    private static boolean isEdgeDecoration(int cp) {
        if (cp == '*' || cp == '＊' || cp == '٭' || cp == '﹡') {
            return true;
        }
        if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
            return true;
        }
        int type = Character.getType(cp);
        return type == Character.MATH_SYMBOL
                || type == Character.CURRENCY_SYMBOL
                || type == Character.MODIFIER_SYMBOL
                || type == Character.OTHER_SYMBOL
                || type == Character.FORMAT
                || type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    /**
     * 按飞书姓名找系统用户：精确 → 去掉首尾星号后的本名 → 忽略大小写 → 去掉 #hex 后的本名
     * → 含本名的候选再精确判定。
     * <p>飞书昵称常带 {@code ★} 前缀（如 {@code ★李敏}），系统账号是没有星的「李敏」；
     * 带星的名字不再按原样优先，避免对上历史上误建的带星重复号。</p>
     * 多名命中时优先无后缀的本名、再按 id 升序。
     */
    public static FileVaultUser findVaultUserByFeishuName(FileVaultUserMapper mapper, String feishuName) {
        if (mapper == null || !StringUtils.hasText(feishuName)) {
            return null;
        }
        String raw = feishuName.trim();
        String decor = stripEdgeDecorations(raw);
        String canon = canonicalName(raw);
        if (!StringUtils.hasText(canon)) {
            return null;
        }

        if (decor.equals(raw)) {
            // 没带装饰符号：沿用原顺序，飞书姓名与系统登录名完全一致优先
            FileVaultUser hit = mapper.selectByUsername(raw);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsernameIgnoreCase(raw);
            if (hit != null) {
                return hit;
            }
        } else {
            // 带星昵称：先按去掉星的本名找人，再退回原样（库里确实存着带星账号时也不丢）
            FileVaultUser hit = mapper.selectByUsername(decor);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsernameIgnoreCase(decor);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsername(raw);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsernameIgnoreCase(raw);
            if (hit != null) {
                return hit;
            }
        }
        if (!canon.equals(raw) && !canon.equals(decor)) {
            FileVaultUser hit = mapper.selectByUsername(canon);
            if (hit != null) {
                return hit;
            }
            hit = mapper.selectByUsernameIgnoreCase(canon);
            if (hit != null) {
                return hit;
            }
        }

        List<FileVaultUser> cands = mapper.selectByUsernameOrCollisionSuffix(canon);
        FileVaultUser picked = pickBest(cands, canon);
        if (picked != null) {
            return picked;
        }
        // 系统里存的姓名本身带装饰符号（★李敏）时，等值查不到，按包含兜底再精确判定
        return pickBest(mapper.selectByUsernameContaining(canon), canon);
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

    /**
     * 飞书首次登录自动建号时的登录名候选（按优先级）。优先中文规范名，其次英文名、工号，最后 open_id 派生名。
     */
    public static List<String> provisionUsernameCandidates(FeishuOauthUser profile) {
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        if (profile == null) {
            return List.of();
        }
        String canon = canonicalName(profile.getName());
        if (StringUtils.hasText(canon)) {
            ordered.add(canon);
        }
        String en = canonicalName(profile.getEnName());
        if (StringUtils.hasText(en)) {
            ordered.add(en);
        }
        String job = firstJobNo(profile);
        if (StringUtils.hasText(job) && job.length() >= 2) {
            ordered.add(job);
        }
        if (StringUtils.hasText(profile.getOpenId())) {
            String oid = profile.getOpenId().trim();
            String tail = oid.length() > 16 ? oid.substring(oid.length() - 12) : oid;
            ordered.add("fs_" + tail);
        }
        return new ArrayList<>(ordered);
    }

    private static String firstJobNo(FeishuOauthUser profile) {
        if (profile == null) {
            return "";
        }
        if (StringUtils.hasText(profile.getUserId())) {
            return profile.getUserId().trim();
        }
        if (StringUtils.hasText(profile.getEmployeeNo())) {
            return profile.getEmployeeNo().trim();
        }
        return "";
    }
}
