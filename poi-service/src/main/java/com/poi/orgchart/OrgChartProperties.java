package com.poi.orgchart;

import com.poi.feishu.FeishuProperties;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 组织架构图 · 飞书多维表格数据源配置。
 *
 * 飞书多维表格是人员数据的唯一真源：本系统只读它渲染架构图，
 * 在系统里增删改人员后回写同一张表，不在本地数据库另存一份人员。
 *
 * 应用凭证优先取 org-chart.app-id/app-secret；为空则回退 feishu.oauth（登录应用）再回退 feishu.dm。
 * 该应用须开通 bitable:app（读写）并对目标 base 有编辑权限。
 */
@Data
@Component
@ConfigurationProperties(prefix = "org-chart")
public class OrgChartProperties {

    /** 总开关：关闭时页面只提示未配置 */
    private boolean enabled = true;

    /** 专用应用凭证，须开通 bitable:app；留空回退 feishu 登录应用 */
    private String appId = "";
    private String appSecret = "";

    /**
     * 通讯录专用应用凭证（仅用于搜索成员 / 取头像）。
     * 需开通 contact:user.base:readonly 且「通讯录权限范围」覆盖目标部门。
     * 留空则回退 appId/appSecret（即与读写表格共用一个应用）。
     *
     * 双应用的意义：读写多维表格必须用有 base 协作权限的应用（能拿到人员字段 avatar_url），
     * 而通讯录搜索需要另一套通讯录权限；两者混用会导致读表丢失 avatar_url 或搜索报无权限。
     */
    private String contactAppId = "";
    private String contactAppSecret = "";

    /** 多维表格 app_token（base 链接里的 /base/xxxx 段） */
    private String appToken = "";
    /** 数据表 table_id（tbl 开头）；与 tableName 二选一 */
    private String tableId = "";
    /** 数据表名，未配 table-id 时按名字解析 */
    private String tableName = "人员架构";

    /** 根节点标题 */
    private String rootTitle = "项目管理-运营组";

    /** 列名映射（与多维表格表头保持一致） */
    private String fieldDept = "部门";
    /** 小组列：硅光 / EML/模块/相干/SMT / 霞胜路 … */
    private String fieldGroup = "小组名";
    /** 角色列：PM / PC / MC / 物料员 … */
    private String fieldRole = "角色名";
    private String fieldName = "姓名";
    /**
     * 人员类型字段（带飞书头像）。架构图的人员姓名与头像优先取这里，
     * 取不到才退回「姓名」文本列。默认指向线上的「角色」列。
     * 留空表示不启用。
     */
    private String fieldPerson = "角色";
    private String fieldDl = "DL";
    private String fieldPending = "待入职";
    private String fieldRemark = "备注";
    private String fieldSort = "排序";
    /** 组号：同一组号里的 PM / PC / MC 在架构图上横向对齐成一行 */
    private String fieldGroupNo = "组号";
    /**
     * 头像列（附件类型）；留空则自动从任意「人员」类型字段取飞书头像。
     * 当前表的「角色」是人员类型，头像即来自这里。
     */
    private String fieldAvatar = "";

    /** 是否允许在系统里增删改并回写飞书（false = 只读展示） */
    private boolean writable = true;

    @Autowired(required = false)
    private FeishuProperties feishuProperties;

    /** 有效 AppId：专配 → 飞书登录应用 → 私信应用 */
    public String resolveAppId() {
        if (StringUtils.hasText(appId)) {
            return appId.trim();
        }
        if (feishuProperties != null) {
            FeishuProperties.Oauth oauth = feishuProperties.getOauth();
            if (oauth != null && StringUtils.hasText(oauth.getAppId())) {
                return oauth.getAppId().trim();
            }
            FeishuProperties.Dm dm = feishuProperties.getDm();
            if (dm != null && StringUtils.hasText(dm.getId())) {
                return dm.getId().trim();
            }
        }
        return "";
    }

    /** 有效 AppSecret：与 resolveAppId 同源顺序 */
    public String resolveAppSecret() {
        if (StringUtils.hasText(appSecret)) {
            return appSecret.trim();
        }
        if (feishuProperties != null) {
            FeishuProperties.Oauth oauth = feishuProperties.getOauth();
            if (oauth != null && StringUtils.hasText(oauth.getAppSecret())) {
                return oauth.getAppSecret().trim();
            }
            FeishuProperties.Dm dm = feishuProperties.getDm();
            if (dm != null && StringUtils.hasText(dm.getSecret())) {
                return dm.getSecret().trim();
            }
        }
        return "";
    }

    /** 通讯录应用 AppId：contactAppId → appId → 飞书登录应用 → 私信应用 */
    public String resolveContactAppId() {
        if (StringUtils.hasText(contactAppId)) {
            return contactAppId.trim();
        }
        return resolveAppId();
    }

    /** 通讯录应用 AppSecret：与 resolveContactAppId 同源顺序 */
    public String resolveContactAppSecret() {
        if (StringUtils.hasText(contactAppSecret)) {
            return contactAppSecret.trim();
        }
        return resolveAppSecret();
    }

    /** 是否配置了独立的通讯录应用（便于日志区分） */
    public boolean hasDedicatedContactApp() {
        return StringUtils.hasText(contactAppId) && StringUtils.hasText(contactAppSecret);
    }

    /** 配置齐不齐（页面据此提示怎么配） */
    public String missingConfigHint() {
        if (!enabled) {
            return "组织架构图已在配置里关闭（org-chart.enabled=false）";
        }
        if (!StringUtils.hasText(appToken)) {
            return "未配置多维表格 base：请设置 ORG_CHART_APP_TOKEN（飞书表格链接里 /base/ 后面那段）";
        }
        if (!StringUtils.hasText(resolveAppId()) || !StringUtils.hasText(resolveAppSecret())) {
            return "未配置飞书应用凭证：请设置 ORG_CHART_APP_ID / ORG_CHART_APP_SECRET（或复用飞书登录应用）";
        }
        if (!StringUtils.hasText(tableId) && !StringUtils.hasText(tableName)) {
            return "未配置数据表：请设置 ORG_CHART_TABLE_ID（tbl 开头）或 ORG_CHART_TABLE_NAME";
        }
        return "";
    }

    public boolean isReady() {
        return missingConfigHint().isEmpty();
    }

    /** 配置自检用：把当前列名映射回显给页面，方便对表头 */
    public java.util.Map<String, String> describeFields() {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        map.put("dept", fieldDept);
        map.put("group", fieldGroup);
        map.put("role", fieldRole);
        map.put("name", fieldName);
        map.put("person", fieldPerson);
        map.put("dl", fieldDl);
        map.put("pending", fieldPending);
        map.put("remark", fieldRemark);
        map.put("sort", fieldSort);
        map.put("groupNo", fieldGroupNo);
        map.put("avatar", fieldAvatar);
        return map;
    }

    /** 便于日志排查，AppId 脱敏 */
    public String maskAppId() {
        String id = resolveAppId();
        if (id.length() < 8) {
            return id.isEmpty() ? "—" : id;
        }
        return id.substring(0, 6) + "…";
    }
}
