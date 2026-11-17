package com.poi.service;

import com.poi.entity.OutThFileRecord;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface OutThService {
    Map<String, Object> listByMonthRange(String startMonth, String endMonth, String tabName, String scope, String username);

    /** 有台账数据的月份（YYYY-MM），用于月份选择器标色 */
    List<String> listAvailableMonths();

    /**
     * 全量状态统计（不受月份查询范围限制）。
     * detail：列表全库各状态计数；todoMarked：已标记待办条数。
     */
    Map<String, Object> statusStats(String username);

    /** 个人首页：单据状态计数 + 表单出苏州→已外发延期统计（按表单数量） */
    Map<String, Object> homeBoard(String username);

    Map<String, Object> saveRemark(String tabName, String startMonth, String endMonth, String remark);
    Map<String, Object> saveFillData(String tabName, String startMonth, String endMonth, java.util.List<Map<String, Object>> rows, String username);
    byte[] exportCsv(String tabName, java.util.List<Map<String, Object>> detailList, java.util.List<Map<String, Object>> todoList);

    /** 导出：表单 / 物料列表 / 暂时无法出口 / 报关资料 / 仓位（xlsx 多 sheet，sheets 为空则全部） */
    byte[] exportAllXlsx(String startMonth, String endMonth, String username,
                         java.util.List<String> sheets, java.util.List<String> formNos) throws Exception;

    /** 按月份范围删除当前页签表数据（detail / todo）；todo 仅本页管理员 */
    int deleteByMonthRange(String tabName, String startMonth, String endMonth, String username);

    Map<String, Object> createDetail(Map<String, Object> row, String fallbackMonth, String username);
    Map<String, Object> updateDetail(Long id, Map<String, Object> row, String fallbackMonth, String username);
    boolean deleteDetailById(Long id, String username);

    Map<String, Object> createTodo(Map<String, Object> row, String fallbackMonth, String username);
    Map<String, Object> updateTodo(Long id, Map<String, Object> row, String fallbackMonth, String username);
    boolean deleteTodoById(Long id, String username);

    /**
     * 管理员变更状态（独立流程），并写入变更记录。
     * detail：本页管理员 或 超级管理员；todo：仅本页管理员。
     * @throws IllegalArgumentException 参数或权限不合法时，message 为对用户友好的中文说明
     */
    Map<String, Object> changeStatus(String tabName, Long recordId, String toStatus, String reason, String arriveThailandDate, String username);

    /** 批量变更状态（同一目标状态与原因） */
    Map<String, Object> changeStatusBatch(String tabName, List<Long> recordIds, String toStatus, String reason, String username);

    /** 列表勾选 → 放入待办（仅本页管理员；已存在来源则跳过） */
    Map<String, Object> pushDetailsToTodo(List<Long> detailIds, String username);

    List<Map<String, Object>> listStatusChangeLogs(String tabName, Long recordId);

    /**
     * 当前用户对本页的角色与能力（能力来自可配置角色权限矩阵；超级管理员全开）。
     * canGrantRoles 仅超级管理员，不进矩阵。
     */
    Map<String, Object> getPageAdminMe(String username);

    /** 角色权限矩阵（仅超级管理员） */
    Map<String, Object> getRolePermissions(String actorUsername);

    /** 保存角色权限矩阵（仅超级管理员） */
    Map<String, Object> saveRolePermissions(String actorUsername, Map<String, Object> matrix);

    /** 列出本页管理员（仅超管可查） */
    List<Map<String, Object>> listPageAdmins(String actorUsername);

    /** 权限管控里的全部账号（仅超管可查） */
    List<Map<String, Object>> listRoleAdminAccounts(String actorUsername);

    /** 表单分享候选人（已授权外发泰国的用户；登录即可读） */
    List<Map<String, Object>> listShareCandidates(String actorUsername);

    /** 授权用户本页角色（仅超级管理员） */
    Map<String, Object> addPageAdmin(String actorUsername, String targetUsername, String roleCode);

    /** 取消本页管理授权（仅超级管理员） */
    void removePageAdmin(String actorUsername, String targetUsername);

    List<Map<String, Object>> listBlockedModels(String username);

    Map<String, Object> createBlockedModel(String model, String remark, String username);

    /** 批量新增料号；已存在的跳过；remark 统一写入本次新增行 */
    Map<String, Object> createBlockedModelsBatch(List<String> models, String remark, String username);

    Map<String, Object> updateBlockedModel(Long id, String model, String remark, String username);

    boolean deleteBlockedModel(Long id, String username);

    List<Map<String, Object>> listCustomsModels(String username);

    /** 待确认报关资料数量：物料管理员/超管全量；PMC 仅本人创建；其他人 0 */
    int countCustomsPendingConfirm(String username);

    Map<String, Object> createCustomsModel(String model, String productName, String username);

    Map<String, Object> createCustomsModelsBatch(List<Map<String, Object>> rows, String username);

    Map<String, Object> updateCustomsModel(Long id, String model, String productName, String username);

    /** 物料管理员确认报关资料（待确认 → 已确认） */
    Map<String, Object> confirmCustomsModels(List<Long> ids, String username);

    boolean deleteCustomsModel(Long id, String username);

    List<Map<String, Object>> listWarehouseLocations(String username);

    Map<String, Object> createWarehouseLocation(String factoryCode, String warehouseName, String sapLocation,
                                                String warehouseStatus, String username);

    Map<String, Object> createWarehouseLocationsBatch(List<Map<String, Object>> rows, String username);

    Map<String, Object> updateWarehouseLocation(Long id, String factoryCode, String warehouseName, String sapLocation,
                                                String warehouseStatus, String username);

    boolean deleteWarehouseLocation(Long id, String username);

    /** 文件记录列表（仅本页管理员或超管）；不含文件二进制 */
    List<Map<String, Object>> listFileRecords(String username);

    /** 上传源文件（原样入库，不做改动） */
    Map<String, Object> uploadFileRecord(MultipartFile file, String remark, String username);

    /** 取源文件原样（含二进制） */
    OutThFileRecord getFileRecordForDownload(Long id, String username);

    boolean deleteFileRecord(Long id, String username);

    // ===== 单据头/明细（整单流程） =====
    Map<String, Object> listForms(String startMonth, String endMonth, String scope, String username);

    Map<String, Object> getForm(Long id);

    Map<String, Object> createForm(Map<String, Object> payload, String fallbackMonth, String username);

    Map<String, Object> createFormFromDetails(List<Long> detailIds, Map<String, Object> header, String fallbackMonth, String username);

    Map<String, Object> updateForm(Long id, Map<String, Object> payload, String fallbackMonth, String username);

    /** 删除单据时同时删除关联物料列表行 */
    boolean deleteForm(Long id, String username);

    Map<String, Object> changeFormStatus(Long formId, String toStatus, String reason, String arriveThailandDate, String username);

    Map<String, Object> changeFormStatusBatch(List<Long> formIds, String toStatus, String reason, String username);

    Map<String, Object> splitForm(Long formId, List<Long> lineIds, String reason, String mode, String username);

    Map<String, Object> mergeForms(List<Long> formIds, String reason, String username);

    Map<String, Object> listLedgerReadonly(String startMonth, String endMonth, String scope, String username);

    Map<String, Object> saveExtendedEntries(List<Map<String, Object>> rows, String username);

    /** 物料管理员：表单备注 + 物料行备注 */
    Map<String, Object> saveAdminRemarks(Long formId, Map<String, Object> payload, String username);

    List<Map<String, Object>> listExtendedEntryHistory(String keyword, Integer limit);

    Map<String, Object> pushFormsToTodo(List<Long> formIds, String username);

    Map<String, Object> removeFormsFromTodo(List<Long> formIds, String username);

    List<Map<String, Object>> listFormStatusLogs(Long formId);

    /** 单张单据操作记录；仅物料管理员 */
    List<Map<String, Object>> listFormOpLogs(Long formId, String username);

    /** 全局操作记录（新增/修改/删除等）；仅物料管理员 */
    List<Map<String, Object>> listRecentOpLogs(String keyword, Integer limit, String username);

    /** 物料管理员（含超级管理员）校验 */
    void requireMaterialAdmin(String username, String denyMessage);

    /** 权限矩阵「超管」校验，供飞书通知等仅超管入口复用 */
    void requireSuperAdmin(String username, String denyMessage);

    Map<String, Object> listFormNoTrace(Long formId);

    /** 表单分享名单 */
    Map<String, Object> getFormShares(Long formId, String username);

    /** 全量覆盖表单分享名单；body.usernames */
    Map<String, Object> saveFormShares(Long formId, List<String> usernames, String username);
}
