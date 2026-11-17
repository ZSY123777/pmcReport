package com.poi.controller;

import com.poi.common.Result;
import com.poi.mtrpart.MaterialAutofillDTO;
import com.poi.mtrpart.MtrPartQueryService;
import com.poi.feishu.FeishuPmcNotifyConfigService;
import com.poi.feishu.FeishuPmcNotifyConfigService.BotUpsertRequest;
import com.poi.feishu.FeishuPmcNotifyConfigService.ChatUpsertRequest;
import com.poi.feishu.FeishuPmcNotifyConfigService.PersonUpsertRequest;
import com.poi.feishu.FeishuPushOutboxService;
import com.poi.service.OutThService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.poi.entity.OutThFileRecord;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/out-th")
public class OutThController {
    private static final DateTimeFormatter EXPORT_FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yy-M-d_HH-mm-ss");

    @Autowired
    private OutThService outThService;

    @Autowired
    private FeishuPmcNotifyConfigService feishuNotifyConfigService;

    @Autowired
    private FeishuPushOutboxService feishuPushOutboxService;

    @Autowired
    private MtrPartQueryService mtrPartQueryService;

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u);
    }

    /** startMonth/endMonth：支持 YYYY-MM-DD（按日出苏州日期）；兼容 YYYY-MM（扩成月初/月末） */
    @GetMapping("/list")
    public Result<?> list(@RequestParam(value = "startMonth", required = false) String startMonth,
                          @RequestParam(value = "endMonth", required = false) String endMonth,
                          @RequestParam(value = "tabName", required = false) String tabName,
                          @RequestParam(value = "scope", required = false, defaultValue = "all") String scope,
                          HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listByMonthRange(startMonth, endMonth, tabName, scope, username(request)));
        } catch (Exception e) {
            log.warn("OutTH 台账查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/available-months")
    public Result<?> availableMonths() {
        try {
            return Result.success("查询成功", outThService.listAvailableMonths());
        } catch (Exception e) {
            log.warn("OutTH 可用月份查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/status-stats")
    public Result<?> statusStats(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.statusStats(username(request)));
        } catch (Exception e) {
            log.warn("OutTH 状态统计失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 个人首页看板：本人单据状态 + 物料延期 */
    @GetMapping("/home-board")
    public Result<?> homeBoard(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.homeBoard(username(request)));
        } catch (Exception e) {
            log.warn("OutTH 个人看板失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/remark/save")
    public Result<?> saveRemark(@RequestBody Map<String, Object> payload) {
        String tabName = payload.get("tabName") == null ? "" : String.valueOf(payload.get("tabName"));
        String startMonth = payload.get("startMonth") == null ? "" : String.valueOf(payload.get("startMonth"));
        String endMonth = payload.get("endMonth") == null ? "" : String.valueOf(payload.get("endMonth"));
        String remark = payload.get("remark") == null ? "" : String.valueOf(payload.get("remark"));
        return Result.success("保存成功", outThService.saveRemark(tabName, startMonth, endMonth, remark));
    }

    @PostMapping("/fill/save")
    public Result<?> saveFillData(@RequestBody Map<String, Object> payload, HttpServletRequest request) {
        String tabName = payload.get("tabName") == null ? "" : String.valueOf(payload.get("tabName"));
        String startMonth = payload.get("startMonth") == null ? "" : String.valueOf(payload.get("startMonth"));
        String endMonth = payload.get("endMonth") == null ? "" : String.valueOf(payload.get("endMonth"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = payload.get("rows") instanceof List ? (List<Map<String, Object>>) payload.get("rows") : List.of();
        try {
            return Result.success("保存成功", outThService.saveFillData(tabName, startMonth, endMonth, rows, username(request)));
        } catch (Exception e) {
            log.warn("OutTH 填报保存失败 tab={} {}-{}", tabName, startMonth, endMonth, e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/range")
    public Result<?> deleteByRange(@RequestParam("tabName") String tabName,
                                   @RequestParam(value = "startMonth", required = false) String startMonth,
                                   @RequestParam(value = "endMonth", required = false) String endMonth,
                                   HttpServletRequest request) {
        try {
            int deleted = outThService.deleteByMonthRange(tabName, startMonth, endMonth, username(request));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("deletedCount", deleted);
            return Result.success("删除成功", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 范围删除失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/detail")
    public Result<?> createDetail(@RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                  @RequestBody Map<String, Object> body,
                                  HttpServletRequest request) {
        try {
            return Result.success("创建成功", outThService.createDetail(body, fallbackMonth, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /**
     * 新增物料自动回填。
     * body: {
     *   "partNoList": ["260-0001", ...],      // 可选：按料号取描述/项目/项目号
     *   "projectNoList": ["500001", ...]      // 可选：按项目号取项目名
     * }
     * 至少提供一类列表。
     */
    @PostMapping("/material-autofill")
    public Result<?> materialAutofill(@RequestBody Map<String, Object> body) {
        try {
            List<String> partNos = resolvePartNoList(body);
            List<String> projectNos = resolveStringList(body, "projectNoList", "projectNos");
            if (partNos.isEmpty() && projectNos.isEmpty()) {
                throw new IllegalArgumentException("请先填写料号或项目号");
            }
            Map<String, MaterialAutofillDTO> byPartNo = partNos.isEmpty()
                    ? new LinkedHashMap<>()
                    : mtrPartQueryService.autofillMapByPartNos(partNos);
            Map<String, MaterialAutofillDTO> byProjectNo = projectNos.isEmpty()
                    ? new LinkedHashMap<>()
                    : mtrPartQueryService.resolveProjectsByProjectNos(projectNos);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("byPartNo", byPartNo);
            data.put("byProjectNo", byProjectNo);
            data.put("count", byPartNo.size());
            data.put("projectCount", byProjectNo.size());
            long found = byPartNo.values().stream().filter(MaterialAutofillDTO::isFound).count();
            long projectFound = byProjectNo.values().stream().filter(MaterialAutofillDTO::isFound).count();
            data.put("foundCount", found);
            data.put("projectFoundCount", projectFound);
            return Result.success(data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 料号自动获取失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /**
     * 按料号批量取 Vw_MtrBasicInfo.Rev（同料号可多版本）。
     * body: { "partNoList": ["260-0001", ...] }
     */
    @PostMapping("/material-revs")
    public Result<?> materialRevs(@RequestBody Map<String, Object> body) {
        try {
            List<String> partNos = resolvePartNoList(body);
            if (partNos.isEmpty()) {
                throw new IllegalArgumentException("请先填写料号");
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("byPartNo", mtrPartQueryService.revsByPartNos(partNos));
            return Result.success(data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 料号版本查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> resolvePartNoList(Map<String, Object> body) {
        return resolveStringList(body, "partNoList", "partNos");
    }

    @SuppressWarnings("unchecked")
    private static List<String> resolveStringList(Map<String, Object> body, String primaryKey, String altKey) {
        if (body == null) {
            return new ArrayList<>();
        }
        Object raw = body.get(primaryKey);
        if (raw == null) {
            raw = body.get(altKey);
        }
        if (raw instanceof List) {
            List<?> list = (List<?>) raw;
            List<String> out = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        if (raw != null) {
            List<String> single = new ArrayList<>(1);
            single.add(String.valueOf(raw));
            return single;
        }
        return new ArrayList<>();
    }

    @PutMapping("/detail/{id}")
    public Result<?> updateDetail(@PathVariable Long id,
                                  @RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                  @RequestBody Map<String, Object> body,
                                  HttpServletRequest request) {
        try {
            Map<String, Object> data = outThService.updateDetail(id, body, fallbackMonth, username(request));
            if (data == null) {
                return Result.error("记录不存在");
            }
            return Result.success("更新成功", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/detail/{id}")
    public Result<?> deleteDetail(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteDetailById(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("删除成功", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/todo")
    public Result<?> createTodo(@RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                @RequestBody Map<String, Object> body,
                                HttpServletRequest request) {
        try {
            return Result.success("创建成功", outThService.createTodo(body, fallbackMonth, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 待办创建失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/todo/{id}")
    public Result<?> updateTodo(@PathVariable Long id,
                                @RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                @RequestBody Map<String, Object> body,
                                HttpServletRequest request) {
        try {
            Map<String, Object> data = outThService.updateTodo(id, body, fallbackMonth, username(request));
            if (data == null) {
                return Result.error("记录不存在");
            }
            return Result.success("更新成功", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 待办更新失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/todo/{id}")
    public Result<?> deleteTodo(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteTodoById(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("已挪出待办", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 待办删除失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 管理员变更状态（需填写原因，并写入变更记录） */
    @PutMapping("/status/change")
    public Result<?> changeStatus(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String tabName = body.get("tabName") == null ? "" : String.valueOf(body.get("tabName"));
            Long recordId = null;
            Object rid = body.get("recordId");
            if (rid instanceof Number) {
                recordId = ((Number) rid).longValue();
            } else if (rid != null && !String.valueOf(rid).trim().isEmpty()) {
                recordId = Long.parseLong(String.valueOf(rid).trim());
            }
            String toStatus = body.get("toStatus") == null ? "" : String.valueOf(body.get("toStatus"));
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            String arriveThailandDate = body.get("arriveThailandDate") == null ? "" : String.valueOf(body.get("arriveThailandDate"));
            return Result.success("状态变更成功", outThService.changeStatus(tabName, recordId, toStatus, reason, arriveThailandDate, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 状态变更失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 批量变更状态 */
    @PutMapping("/status/change-batch")
    public Result<?> changeStatusBatch(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String tabName = body.get("tabName") == null ? "" : String.valueOf(body.get("tabName"));
            String toStatus = body.get("toStatus") == null ? "" : String.valueOf(body.get("toStatus"));
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            List<Long> ids = new java.util.ArrayList<>();
            Object raw = body.get("recordIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) ids.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            return Result.success("批量状态变更完成", outThService.changeStatusBatch(tabName, ids, toStatus, reason, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 批量状态变更失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 列表勾选放入待办 */
    @PostMapping("/todo/from-details")
    public Result<?> pushDetailsToTodo(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> ids = new java.util.ArrayList<>();
            Object raw = body.get("detailIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) ids.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            return Result.success("已放入待办", outThService.pushDetailsToTodo(ids, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 放入待办失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 查询某条记录的状态变更记录（登录用户均可查看） */
    @GetMapping("/status/logs")
    public Result<?> statusLogs(@RequestParam("tabName") String tabName,
                                @RequestParam("recordId") Long recordId) {
        try {
            return Result.success("查询成功", outThService.listStatusChangeLogs(tabName, recordId));
        } catch (Exception e) {
            log.warn("OutTH 状态变更记录查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 当前登录用户对本页的管理权限 */
    @GetMapping("/page-admins/me")
    public Result<?> pageAdminMe(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.getPageAdminMe(username(request)));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 权限管控账号名单（仅超管） */
    @GetMapping("/page-admins/accounts")
    public Result<?> listRoleAdminAccounts(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listRoleAdminAccounts(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 本页管理员名单（仅超管） */
    @GetMapping("/page-admins")
    public Result<?> listPageAdmins(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listPageAdmins(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 表单分享候选人（登录即可；不含授权元数据） */
    @GetMapping("/share-candidates")
    public Result<?> listShareCandidates(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listShareCandidates(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 授权用户管理 OutTH（仅超级管理员） */
    @PostMapping("/page-admins")
    public Result<?> addPageAdmin(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String target = body.get("username") == null ? "" : String.valueOf(body.get("username"));
            String roleCode = body.get("roleCode") == null ? "" : String.valueOf(body.get("roleCode"));
            return Result.success("已授权", outThService.addPageAdmin(username(request), target, roleCode));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 取消本页管理授权（仅超级管理员） */
    @DeleteMapping("/page-admins")
    public Result<?> removePageAdmin(@RequestParam("username") String targetUsername, HttpServletRequest request) {
        try {
            outThService.removePageAdmin(username(request), targetUsername);
            return Result.success("已取消授权", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 角色权限矩阵（仅超级管理员） */
    @GetMapping("/role-permissions")
    public Result<?> getRolePermissions(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.getRolePermissions(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 保存角色权限矩阵（仅超级管理员） */
    @PutMapping("/role-permissions")
    public Result<?> saveRolePermissions(@RequestBody(required = false) Map<String, Object> body,
                                         HttpServletRequest request) {
        try {
            return Result.success("已保存", outThService.saveRolePermissions(username(request), body));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/blocked-models")
    public Result<?> listBlockedModels(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listBlockedModels(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/blocked-models")
    public Result<?> createBlockedModel(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String model = body.get("model") == null ? "" : String.valueOf(body.get("model"));
            String remark = body.get("remark") == null ? "" : String.valueOf(body.get("remark"));
            return Result.success("已新增", outThService.createBlockedModel(model, remark, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/blocked-models/batch")
    public Result<?> createBlockedModelsBatch(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<String> models = new ArrayList<>();
            Object raw = body == null ? null : body.get("models");
            if (raw instanceof List) {
                List<?> list = (List<?>) raw;
                for (Object item : list) {
                    if (item != null) models.add(String.valueOf(item));
                }
            } else if (body != null && body.get("model") != null) {
                models.add(String.valueOf(body.get("model")));
            }
            String remark = body == null || body.get("remark") == null ? "" : String.valueOf(body.get("remark"));
            Map<String, Object> data = outThService.createBlockedModelsBatch(models, remark, username(request));
            int created = data.get("createdCount") instanceof Number ? ((Number) data.get("createdCount")).intValue() : 0;
            int skipped = data.get("skippedCount") instanceof Number ? ((Number) data.get("skippedCount")).intValue() : 0;
            String msg = "已新增 " + created + " 条" + (skipped > 0 ? "，跳过已存在 " + skipped + " 条" : "");
            return Result.success(msg, data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/blocked-models/{id}")
    public Result<?> updateBlockedModel(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String model = body.get("model") == null ? "" : String.valueOf(body.get("model"));
            String remark = body.get("remark") == null ? "" : String.valueOf(body.get("remark"));
            return Result.success("已更新", outThService.updateBlockedModel(id, model, remark, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/blocked-models/{id}")
    public Result<?> deleteBlockedModel(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteBlockedModel(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("已删除", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/customs-models")
    public Result<?> listCustomsModels(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listCustomsModels(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/customs-models/pending-count")
    public Result<?> countCustomsPending(HttpServletRequest request) {
        try {
            int count = outThService.countCustomsPendingConfirm(username(request));
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("count", count);
            return Result.success("查询成功", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/customs-models")
    public Result<?> createCustomsModel(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String model = body.get("model") == null ? "" : String.valueOf(body.get("model"));
            String productName = body.get("productName") == null ? "" : String.valueOf(body.get("productName"));
            return Result.success("已新增", outThService.createCustomsModel(model, productName, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/customs-models/batch")
    public Result<?> createCustomsModelsBatch(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Map<String, Object>> rows = new ArrayList<>();
            Object rawRows = body == null ? null : body.get("rows");
            if (rawRows instanceof List) {
                List<?> list = (List<?>) rawRows;
                for (Object item : list) {
                    if (item instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> row = (Map<String, Object>) item;
                        rows.add(row);
                    } else if (item != null) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("model", String.valueOf(item));
                        row.put("productName", "");
                        rows.add(row);
                    }
                }
            } else {
                Object raw = body == null ? null : body.get("models");
                if (raw instanceof List) {
                    List<?> list = (List<?>) raw;
                    for (Object item : list) {
                        if (item == null) continue;
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("model", String.valueOf(item));
                        row.put("productName", "");
                        rows.add(row);
                    }
                } else if (body != null && body.get("model") != null) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("model", String.valueOf(body.get("model")));
                    row.put("productName", body.get("productName") == null ? "" : String.valueOf(body.get("productName")));
                    rows.add(row);
                }
            }
            Map<String, Object> data = outThService.createCustomsModelsBatch(rows, username(request));
            int created = data.get("createdCount") instanceof Number ? ((Number) data.get("createdCount")).intValue() : 0;
            int skipped = data.get("skippedCount") instanceof Number ? ((Number) data.get("skippedCount")).intValue() : 0;
            String status = data.get("confirmStatus") == null ? "" : String.valueOf(data.get("confirmStatus"));
            String msg = "已新增 " + created + " 条"
                    + (skipped > 0 ? "，跳过已存在 " + skipped + " 条" : "")
                    + ("待确认".equals(status) ? "（待物料管理员确认）" : "");
            return Result.success(msg, data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/customs-models/confirm")
    public Result<?> confirmCustomsModels(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> ids = new ArrayList<>();
            Object raw = body == null ? null : body.get("ids");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) {
                        ids.add(((Number) o).longValue());
                    } else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            Map<String, Object> data = outThService.confirmCustomsModels(ids, username(request));
            int confirmed = data.get("confirmedCount") instanceof Number ? ((Number) data.get("confirmedCount")).intValue() : 0;
            return Result.success("已确认 " + confirmed + " 条", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/customs-models/{id}")
    public Result<?> updateCustomsModel(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String model = body.get("model") == null ? "" : String.valueOf(body.get("model"));
            String productName = body.get("productName") == null ? "" : String.valueOf(body.get("productName"));
            return Result.success("已更新", outThService.updateCustomsModel(id, model, productName, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/customs-models/{id}")
    public Result<?> deleteCustomsModel(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteCustomsModel(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("已删除", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/warehouse-locations")
    public Result<?> listWarehouseLocations(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listWarehouseLocations(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/warehouse-locations/batch")
    public Result<?> createWarehouseLocationsBatch(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = body.get("rows") instanceof List
                    ? (List<Map<String, Object>>) body.get("rows") : List.of();
            Map<String, Object> data = outThService.createWarehouseLocationsBatch(rows, username(request));
            int created = data.get("createdCount") == null ? 0 : ((Number) data.get("createdCount")).intValue();
            int skipped = data.get("skippedCount") == null ? 0 : ((Number) data.get("skippedCount")).intValue();
            String msg = "导入完成：新增 " + created + " 条" + (skipped > 0 ? "，跳过 " + skipped + " 条" : "");
            return Result.success(msg, data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/warehouse-locations")
    public Result<?> createWarehouseLocation(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String factoryCode = body.get("factoryCode") == null ? "" : String.valueOf(body.get("factoryCode"));
            String warehouseName = body.get("warehouseName") == null ? "" : String.valueOf(body.get("warehouseName"));
            String sapLocation = body.get("sapLocation") == null ? "" : String.valueOf(body.get("sapLocation"));
            String warehouseStatus = body.get("warehouseStatus") == null ? "" : String.valueOf(body.get("warehouseStatus"));
            return Result.success("已新增", outThService.createWarehouseLocation(
                    factoryCode, warehouseName, sapLocation, warehouseStatus, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/warehouse-locations/{id:\\d+}")
    public Result<?> updateWarehouseLocation(@PathVariable Long id, @RequestBody Map<String, Object> body,
                                             HttpServletRequest request) {
        try {
            String factoryCode = body.get("factoryCode") == null ? "" : String.valueOf(body.get("factoryCode"));
            String warehouseName = body.get("warehouseName") == null ? "" : String.valueOf(body.get("warehouseName"));
            String sapLocation = body.get("sapLocation") == null ? "" : String.valueOf(body.get("sapLocation"));
            String warehouseStatus = body.get("warehouseStatus") == null ? "" : String.valueOf(body.get("warehouseStatus"));
            return Result.success("已更新", outThService.updateWarehouseLocation(
                    id, factoryCode, warehouseName, sapLocation, warehouseStatus, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/warehouse-locations/{id:\\d+}")
    public Result<?> deleteWarehouseLocation(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteWarehouseLocation(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("已删除", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 文件记录列表（仅管理员，不含二进制） */
    @GetMapping("/files")
    public Result<?> listFiles(HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listFileRecords(username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 文件列表失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 上传源文件（原样保存） */
    @PostMapping("/files")
    public Result<?> uploadFile(@RequestParam("file") MultipartFile file,
                                @RequestParam(value = "remark", required = false) String remark,
                                HttpServletRequest request) {
        try {
            return Result.success("上传成功", outThService.uploadFileRecord(file, remark, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 文件上传失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 下载源文件（原样字节，不改动） */
    @GetMapping("/files/{id}/download")
    public void downloadFile(@PathVariable Long id, HttpServletRequest request, HttpServletResponse response) {
        try {
            OutThFileRecord row = outThService.getFileRecordForDownload(id, username(request));
            String fileName = row.getFileName() == null || row.getFileName().isBlank()
                    ? ("out-th-file-" + id)
                    : row.getFileName();
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            String contentType = row.getContentType();
            if (contentType == null || contentType.isBlank()) {
                contentType = "application/octet-stream";
            }
            response.setContentType(contentType);
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.setContentLengthLong(row.getFileData().length);
            response.getOutputStream().write(row.getFileData());
            response.getOutputStream().flush();
        } catch (IllegalArgumentException e) {
            try {
                response.setStatus(400);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":400,\"message\":\"" + e.getMessage().replace("\"", "'") + "\"}");
            } catch (Exception ignore) {
            }
        } catch (Exception e) {
            log.warn("OutTH 文件下载失败", e);
            try {
                response.setStatus(500);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":500,\"message\":\"下载失败\"}");
            } catch (Exception ignore) {
            }
        }
    }

    @DeleteMapping("/files/{id}")
    public Result<?> deleteFile(@PathVariable Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteFileRecord(id, username(request))) {
                return Result.error("记录不存在或已删除");
            }
            return Result.success("已删除", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 文件删除失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    // ===== 单据头/明细（整单流程） =====
    /** startMonth/endMonth：支持 YYYY-MM-DD；兼容 YYYY-MM */
    @GetMapping("/forms")
    public Result<?> listForms(@RequestParam(value = "startMonth", required = false) String startMonth,
                               @RequestParam(value = "endMonth", required = false) String endMonth,
                               @RequestParam(value = "scope", required = false, defaultValue = "all") String scope,
                               HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listForms(startMonth, endMonth, scope, username(request)));
        } catch (Exception e) {
            log.warn("OutTH 单据列表查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/forms/{id}")
    public Result<?> getForm(@PathVariable Long id) {
        try {
            Map<String, Object> data = outThService.getForm(id);
            if (data == null) return Result.error("单据不存在");
            return Result.success("查询成功", data);
        } catch (Exception e) {
            log.warn("OutTH 单据详情查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/forms/{id}/shares")
    public Result<?> getFormShares(@PathVariable Long id, HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.getFormShares(id, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 单据分享查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/forms/{id}/shares")
    public Result<?> saveFormShares(@PathVariable Long id,
                                    @RequestBody Map<String, Object> body,
                                    HttpServletRequest request) {
        try {
            List<String> usernames = new ArrayList<>();
            Object raw = body == null ? null : body.get("usernames");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        usernames.add(String.valueOf(o).trim());
                    }
                }
            }
            return Result.success("保存成功", outThService.saveFormShares(id, usernames, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 单据分享保存失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/forms")
    public Result<?> createForm(@RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                              @RequestBody Map<String, Object> body,
                              HttpServletRequest request) {
        try {
            return Result.success("创建成功", outThService.createForm(body, fallbackMonth, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/forms/from-details")
    public Result<?> createFormFromDetails(@RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                           @RequestBody Map<String, Object> body,
                                           HttpServletRequest request) {
        try {
            List<Long> detailIds = new ArrayList<>();
            Object raw = body.get("detailIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) detailIds.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        detailIds.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> header = body.get("header") instanceof Map
                    ? (Map<String, Object>) body.get("header")
                    : body;
            return Result.success("创建成功",
                    outThService.createFormFromDetails(detailIds, header, fallbackMonth, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/forms/{id}")
    public Result<?> updateForm(@PathVariable Long id,
                                @RequestParam(value = "fallbackMonth", required = false) String fallbackMonth,
                                @RequestBody Map<String, Object> body,
                                HttpServletRequest request) {
        try {
            Map<String, Object> data = outThService.updateForm(id, body, fallbackMonth, username(request));
            if (data == null) return Result.error("单据不存在");
            return Result.success("更新成功", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/forms/{id}")
    public Result<?> deleteForm(@PathVariable Long id, HttpServletRequest request) {
        return doDeleteForm(id, request);
    }

    /** POST 删除：避免部分代理/网关拦截 DELETE 导致前端 Network Error */
    @PostMapping("/forms/{id}/delete")
    public Result<?> deleteFormByPost(@PathVariable Long id, HttpServletRequest request) {
        return doDeleteForm(id, request);
    }

    private Result<?> doDeleteForm(Long id, HttpServletRequest request) {
        try {
            if (!outThService.deleteForm(id, username(request))) {
                return Result.error("单据不存在或已删除");
            }
            return Result.success("已删除单据及关联物料", null);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/forms/{id}/admin-remarks")
    public Result<?> saveAdminRemarks(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            Map<String, Object> data = outThService.saveAdminRemarks(id, body, username(request));
            if (data == null) return Result.error("单据不存在");
            return Result.success("备注已保存", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/forms/{id}/status")
    public Result<?> changeFormStatus(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String toStatus = body.get("toStatus") == null ? "" : String.valueOf(body.get("toStatus"));
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            String arriveThailandDate = body.get("arriveThailandDate") == null ? "" : String.valueOf(body.get("arriveThailandDate"));
            return Result.success("状态变更成功", outThService.changeFormStatus(id, toStatus, reason, arriveThailandDate, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/forms/status/change-batch")
    public Result<?> changeFormStatusBatch(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            String toStatus = body.get("toStatus") == null ? "" : String.valueOf(body.get("toStatus"));
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            List<Long> ids = new ArrayList<>();
            Object raw = body.get("formIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) ids.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            return Result.success("批量状态变更完成", outThService.changeFormStatusBatch(ids, toStatus, reason, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/forms/{id}/split")
    public Result<?> splitForm(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> lineIds = new ArrayList<>();
            Object raw = body.get("lineIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) lineIds.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        lineIds.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            String mode = body.get("mode") == null ? "group" : String.valueOf(body.get("mode"));
            return Result.success("拆单成功", outThService.splitForm(id, lineIds, reason, mode, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/forms/merge")
    public Result<?> mergeForms(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> formIds = new ArrayList<>();
            Object raw = body.get("formIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) formIds.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        formIds.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason"));
            return Result.success("合单成功", outThService.mergeForms(formIds, reason, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** startMonth/endMonth：支持 YYYY-MM-DD；兼容 YYYY-MM */
    @GetMapping("/ledger-readonly")
    public Result<?> ledgerReadonly(@RequestParam(value = "startMonth", required = false) String startMonth,
                                    @RequestParam(value = "endMonth", required = false) String endMonth,
                                    @RequestParam(value = "scope", required = false, defaultValue = "all") String scope,
                                    HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listLedgerReadonly(startMonth, endMonth, scope, username(request)));
        } catch (Exception e) {
            log.warn("OutTH 只读台账查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/extended-entries/save")
    public Result<?> saveExtendedEntries(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = body.get("rows") instanceof List ? (List<Map<String, Object>>) body.get("rows") : List.of();
            return Result.success("保存成功", outThService.saveExtendedEntries(rows, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("OutTH 扩展录入保存失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/extended-entries/history")
    public Result<?> extendedEntryHistory(@RequestParam(value = "keyword", required = false) String keyword,
                                          @RequestParam(value = "limit", required = false) Integer limit) {
        try {
            return Result.success("查询成功", outThService.listExtendedEntryHistory(keyword, limit));
        } catch (Exception e) {
            log.warn("OutTH 扩展录入历史查询失败", e);
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/forms/todo")
    public Result<?> pushFormsToTodo(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> ids = new ArrayList<>();
            Object raw = body.get("formIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) ids.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            return Result.success("已放入待办", outThService.pushFormsToTodo(ids, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/forms/todo")
    public Result<?> removeFormsFromTodo(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        try {
            List<Long> ids = new ArrayList<>();
            Object raw = body.get("formIds");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (o instanceof Number) ids.add(((Number) o).longValue());
                    else if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        ids.add(Long.parseLong(String.valueOf(o).trim()));
                    }
                }
            }
            return Result.success("已取消待办", outThService.removeFormsFromTodo(ids, username(request)));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/forms/{id}/status/logs")
    public Result<?> formStatusLogs(@PathVariable Long id) {
        try {
            return Result.success("查询成功", outThService.listFormStatusLogs(id));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/forms/{id}/op-logs")
    public Result<?> formOpLogs(@PathVariable Long id, HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listFormOpLogs(id, username(request)));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/op-logs")
    public Result<?> recentOpLogs(@RequestParam(value = "keyword", required = false) String keyword,
                                  @RequestParam(value = "limit", required = false) Integer limit,
                                  HttpServletRequest request) {
        try {
            return Result.success("查询成功", outThService.listRecentOpLogs(keyword, limit, username(request)));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    /** 外发泰国页内飞书通知（群文案 / 私信开关），与框架「机器人配置」分开 */
    @GetMapping("/feishu-notify")
    public Result<?> feishuNotify(HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可查看飞书通知配置");
            return Result.success("查询成功", feishuNotifyConfigService.buildOutThNotifyView());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/feishu-notify")
    public Result<?> saveFeishuNotify(@RequestBody BotUpsertRequest body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            return Result.success("已保存", feishuNotifyConfigService.saveOutThNotify(body));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/feishu-notify/test-group")
    public Result<?> testFeishuGroup(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可发送飞书测试");
            String eventKey = body == null || body.get("eventKey") == null ? "" : String.valueOf(body.get("eventKey"));
            int sent = feishuNotifyConfigService.sendOutThGroupTest(eventKey);
            return Result.success("群测试已发送 " + sent + " 个群", Map.of("sent", sent));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/feishu-notify/chats")
    public Result<?> createFeishuChat(@RequestBody ChatUpsertRequest body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            feishuNotifyConfigService.createChat(body);
            return Result.success("推送群已添加", feishuNotifyConfigService.buildOutThNotifyView());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/feishu-notify/chats/{id}")
    public Result<?> updateFeishuChat(@PathVariable Long id, @RequestBody ChatUpsertRequest body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            feishuNotifyConfigService.updateChat(id, body);
            return Result.success("已保存", feishuNotifyConfigService.buildOutThNotifyView());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @DeleteMapping("/feishu-notify/chats/{id}")
    public Result<?> deleteFeishuChat(@PathVariable Long id, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            feishuNotifyConfigService.deleteChat(id);
            return Result.success("已删除", feishuNotifyConfigService.buildOutThNotifyView());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/feishu-notify/chats/{id}/refresh-name")
    public Result<?> refreshFeishuChatName(@PathVariable Long id, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            String name = feishuNotifyConfigService.refreshOutThChatName(id);
            Map<String, Object> view = feishuNotifyConfigService.buildOutThNotifyView();
            view.put("refreshedName", name);
            return Result.success("已更新群名", view);
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PutMapping("/feishu-notify/persons/{id}")
    public Result<?> updateFeishuPerson(@PathVariable Long id, @RequestBody PersonUpsertRequest body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可修改飞书通知配置");
            feishuNotifyConfigService.updatePersonOpenId(id, body);
            return Result.success("已保存", feishuNotifyConfigService.buildOutThNotifyView());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/feishu-notify/records")
    public Result<?> feishuRecords(@RequestParam(value = "channel", required = false) String channel,
                                   @RequestParam(value = "status", required = false) String status,
                                   @RequestParam(value = "formNo", required = false) String formNo,
                                   @RequestParam(value = "page", defaultValue = "1") int page,
                                   @RequestParam(value = "size", defaultValue = "20") int size,
                                   HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可查看飞书通知配置");
            return Result.success("查询成功", feishuPushOutboxService.listHistory(
                    channel, status, formNo, null, page, size, FeishuPushOutboxService.BIZ_OUTTH_FORM));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/feishu-notify/records/{id}")
    public Result<?> feishuRecord(@PathVariable long id, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可查看飞书通知配置");
            Map<String, Object> detail = feishuPushOutboxService.getHistoryDetail(id);
            Object biz = detail == null ? null : detail.get("bizType");
            if (detail == null || !FeishuPushOutboxService.BIZ_OUTTH_FORM.equals(String.valueOf(biz))) {
                return Result.error("记录不存在");
            }
            return Result.success("查询成功", detail);
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/feishu-notify/test-dm")
    public Result<?> testFeishuDm(@RequestBody(required = false) Map<String, Object> body, HttpServletRequest request) {
        try {
            outThService.requireMaterialAdmin(username(request), "仅物料管理员可发送飞书测试");
            String eventKey = body == null || body.get("eventKey") == null ? "" : String.valueOf(body.get("eventKey"));
            List<String> openIds = new ArrayList<>();
            if (body != null && body.get("openIds") instanceof List) {
                for (Object o : (List<?>) body.get("openIds")) {
                    if (o != null && !String.valueOf(o).trim().isEmpty()) openIds.add(String.valueOf(o).trim());
                }
            }
            return Result.success("私信测试已发送", feishuNotifyConfigService.sendOutThDmTest(eventKey, openIds));
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @GetMapping("/forms/{id}/form-no-trace")
    public Result<?> formNoTrace(@PathVariable Long id) {
        try {
            return Result.success("查询成功", outThService.listFormNoTrace(id));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error(ApiMessageUtils.toUserMessage(e));
        }
    }

    @PostMapping("/export")
    public void export(@RequestBody Map<String, Object> payload, HttpServletResponse response) {
        try {
            String tabName = payload.get("tabName") == null ? "" : String.valueOf(payload.get("tabName"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> detailList = payload.get("detailList") instanceof List ? (List<Map<String, Object>>) payload.get("detailList") : List.of();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> todoList = payload.get("todoList") instanceof List ? (List<Map<String, Object>>) payload.get("todoList") : List.of();
            byte[] bytes = outThService.exportCsv(tabName, detailList, todoList);
            String namePrefix = "todo".equalsIgnoreCase(tabName) ? "OutTH_待办" : "OutTH_外发单详细";
            String fileName = namePrefix + "_" + LocalDateTime.now().format(EXPORT_FILE_TIME_FORMATTER) + ".csv";
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("text/csv;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (Exception e) {
            try {
                response.setStatus(500);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":500,\"message\":\"导出失败: " + e.getMessage() + "\"}");
            } catch (Exception ignore) {
            }
        }
    }

    @PostMapping("/export-all")
    public void exportAll(@RequestBody(required = false) Map<String, Object> payload,
                          HttpServletRequest request,
                          HttpServletResponse response) {
        try {
            Map<String, Object> body = payload == null ? Map.of() : payload;
            String startMonth = body.get("startMonth") == null ? null : String.valueOf(body.get("startMonth"));
            String endMonth = body.get("endMonth") == null ? null : String.valueOf(body.get("endMonth"));
            java.util.List<String> sheets = null;
            Object sheetsRaw = body.get("sheets");
            if (sheetsRaw instanceof java.util.List) {
                java.util.List<?> list = (java.util.List<?>) sheetsRaw;
                sheets = new java.util.ArrayList<>();
                for (Object o : list) {
                    if (o != null) sheets.add(String.valueOf(o));
                }
            }
            java.util.List<String> formNos = null;
            Object formNosRaw = body.get("formNos");
            if (formNosRaw instanceof java.util.List) {
                java.util.List<?> list = (java.util.List<?>) formNosRaw;
                formNos = new java.util.ArrayList<>();
                for (Object o : list) {
                    if (o != null) {
                        String value = String.valueOf(o).trim();
                        if (!value.isEmpty()) formNos.add(value);
                    }
                }
            }
            byte[] bytes = outThService.exportAllXlsx(startMonth, endMonth, username(request), sheets, formNos);
            boolean allSheets = sheets == null || sheets.isEmpty() || sheets.size() >= 4;
            String fileName = (allSheets ? "OutTH_全部_" : "OutTH_导出_")
                    + LocalDateTime.now().format(EXPORT_FILE_TIME_FORMATTER) + ".xlsx";
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (Exception e) {
            try {
                response.setStatus(500);
                response.setContentType("application/json;charset=UTF-8");
                String msg = e.getMessage() == null ? "导出失败" : e.getMessage().replace("\"", "'");
                response.getWriter().write("{\"code\":500,\"message\":\"导出失败: " + msg + "\"}");
            } catch (Exception ignore) {
            }
        }
    }
}
