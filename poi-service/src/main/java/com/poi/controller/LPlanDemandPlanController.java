package com.poi.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.common.Result;
import com.poi.entity.DemandPlanChangeDataLog;
import com.poi.mapper.DemandPlanChangeDataLogMapper;
import com.poi.service.DemandPlanBetaRampService;
import com.poi.service.DemandPlanPageManualService;
import com.poi.service.DemandPlanService;
import com.poi.service.DemandPlanYieldService;
import com.poi.service.impl.DemandPlanStyledExportService;
import com.poi.util.DemandPlanYieldMatchKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * 需求计划接口（demandPlan 页面专用，与 lplan 投产计划分离）
 */
@Slf4j
@RestController
@RequestMapping("/lplan/demand-plan")
public class LPlanDemandPlanController {
    private static final DateTimeFormatter EXPORT_FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yy-M-d HH-mm-ss");

    @Autowired
    private DemandPlanService demandPlanService;

    @Autowired
    private DemandPlanYieldService demandPlanYieldService;

    @Autowired
    private DemandPlanBetaRampService betaRampService;

    @Autowired
    private DemandPlanStyledExportService demandPlanStyledExportService;

    @Autowired
    private DemandPlanChangeDataLogMapper demandPlanChangeDataLogMapper;

    @Autowired
    private DemandPlanPageManualService demandPlanPageManualService;

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * 列表：按年份或年区间查询；返回行上带 yieldMatched / yieldMatchText（与同年份区间良率表做项目五键匹配，不落库）。
     *
     * @param year 年份（可选）
     * @return 列表数据
     */
    @GetMapping("/list")
    public Result<?> list(@RequestParam(value = "year", required = false) Integer year,
                          @RequestParam(value = "startYear", required = false) Integer startYear,
                          @RequestParam(value = "endYear", required = false) Integer endYear,
                          @RequestParam(value = "keyword", required = false) String keyword,
                          @RequestParam(value = "pc", required = false) String pc) {
        try {
            if (year != null) {
                List<Map<String, Object>> list = demandPlanService.listByYear(year, pc);
                attachDemandPlanYieldFiveKeyMatch(list, year, year);
                return Result.success("查询成功", list);
            }
            if (startYear == null || endYear == null) {
                return Result.success("查询成功", List.of());
            }
            List<Map<String, Object>> list = demandPlanService.listByYearRange(startYear, endYear, keyword, pc);
            attachDemandPlanYieldFiveKeyMatch(list, startYear, endYear);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("需求计划列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 变更数据弹窗专用查询：一次返回投产明细行（含 yieldMatched）与同年份区间内的良率表行，按 startYear/endYear（含）查询。
     * data：rows, yieldRows, total, yieldTotal, yieldMatchedCount, yieldUnmatchedCount
     */
    @GetMapping("/change-data/dialog/list")
    public Result<?> changeDataDialogList(@RequestParam(value = "startYear", required = false) Integer startYear,
                                          @RequestParam(value = "endYear", required = false) Integer endYear,
                                          @RequestParam(value = "keyword", required = false) String keyword,
                                          @RequestParam(value = "pc", required = false) String pc) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (startYear == null || endYear == null) {
                payload.put("rows", List.of());
                payload.put("yieldRows", List.of());
                payload.put("total", 0);
                payload.put("yieldTotal", 0);
                payload.put("yieldMatchedCount", 0);
                payload.put("yieldUnmatchedCount", 0);
                return Result.success("查询成功", payload);
            }
            List<Map<String, Object>> rows = demandPlanService.listByYearRange(startYear, endYear, keyword, pc);
            attachDemandPlanYieldFiveKeyMatch(rows, startYear, endYear);
            int matchedCount = 0;
            for (Map<String, Object> row : rows) {
                if (Boolean.TRUE.equals(row.get("yieldMatched"))) {
                    matchedCount++;
                }
            }
            List<Map<String, Object>> yieldRows = demandPlanYieldService.listByYearRange(startYear, endYear);
            payload.put("rows", rows);
            payload.put("yieldRows", yieldRows);
            payload.put("total", rows.size());
            payload.put("yieldTotal", yieldRows.size());
            payload.put("yieldMatchedCount", matchedCount);
            payload.put("yieldUnmatchedCount", Math.max(0, rows.size() - matchedCount));
            return Result.success("查询成功", payload);
        } catch (Exception e) {
            log.error("变更数据弹窗专用列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 查询口径：用年区间（含）内良率表行构「项目五键」集合，为每行写入 yieldMatched、yieldMatchText（仅内存展示，不落库）。
     */
    private void attachDemandPlanYieldFiveKeyMatch(List<Map<String, Object>> rows, int startYear, int endYear) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Map<String, Object>> yieldRows = demandPlanYieldService.listByYearRange(startYear, endYear);
        Set<String> yieldKeySet = new HashSet<>();
        for (Map<String, Object> yieldRow : yieldRows) {
            String k = DemandPlanYieldMatchKeys.buildKey(yieldRow);
            if (k != null && !k.isEmpty()) {
                yieldKeySet.add(k);
            }
        }
        for (Map<String, Object> row : rows) {
            String rowKey = DemandPlanYieldMatchKeys.buildKey(row);
            boolean matched = rowKey != null && !rowKey.isEmpty() && yieldKeySet.contains(rowKey);
            row.put("yieldMatched", matched);
            row.put("yieldMatchText", matched ? "是" : "否");
        }
    }

    /**
     * 导入项目保存
     *
     * @param requestBody { data: [...], year: "2026" }
     */
    @PostMapping("/projects")
    public Result<?> saveProjects(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanService.saveProjects(dataList, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("需求计划导入保存失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 项目信息变更保存（按旧项目键更新）
     *
     * @param requestBody { data: [...], year: "2026" }
     */
    @PostMapping("/projects/update")
    public Result<?> updateProjects(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanService.updateProjects(dataList, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("需求计划项目信息变更保存失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 变更数据保存
     *
     * @param requestBody { data: [...], year: "2026" }
     */
    @PostMapping("/change-data")
    public Result<?> saveChangeData(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanService.saveChangeData(dataList, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("需求计划变更数据保存失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 变更数据修改日志列表（分页；按年份范围；可选操作时间起止）
     */
    @GetMapping("/change-data/log/list")
    public Result<?> changeDataLogList(@RequestParam(value = "year", required = false) Integer year,
                                       @RequestParam(value = "startYear", required = false) Integer startYear,
                                       @RequestParam(value = "endYear", required = false) Integer endYear,
                                       @RequestParam(value = "pageNum", required = false, defaultValue = "1") Integer pageNum,
                                       @RequestParam(value = "pageSize", required = false, defaultValue = "20") Integer pageSize,
                                       @RequestParam(value = "timeStart", required = false) String timeStart,
                                       @RequestParam(value = "timeEnd", required = false) String timeEnd) {
        try {
            Integer sy = startYear != null ? startYear : year;
            Integer ey = endYear != null ? endYear : year;
            if (sy == null || ey == null) {
                return Result.error("请指定年份或年份范围");
            }
            LocalDateTime ts = (timeStart != null && !timeStart.trim().isEmpty()) ? parseDateTime(timeStart) : null;
            LocalDateTime te = (timeEnd != null && !timeEnd.trim().isEmpty()) ? parseDateTime(timeEnd) : null;
            Map<String, Object> data = demandPlanService.listChangeDataLogsPage(sy, ey, pageNum, pageSize, ts, te);
            return Result.success("查询成功", data);
        } catch (Exception e) {
            log.error("变更数据修改日志列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 变更数据修改日志明细
     */
    @GetMapping("/change-data/log/detail")
    public Result<?> changeDataLogDetail(@RequestParam(value = "id", required = false) Long id) {
        try {
            Map<String, Object> detail = demandPlanService.getChangeDataLogDetail(id);
            return Result.success("查询成功", detail);
        } catch (Exception e) {
            log.error("变更数据修改日志明细查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @GetMapping("/change-data/log/restore-preview")
    public Result<?> restoreChangeDataLogPreview(@RequestParam(value = "id", required = false) Long id) {
        try {
            if (id == null) {
                return Result.error("请传入有效的日志 id");
            }
            Map<String, Object> detail = demandPlanService.previewRestoreFromChangeDataLog(id);
            return Result.success("查询成功", detail);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return Result.error(ex.getMessage());
        } catch (Exception e) {
            log.error("变更数据恢复预览查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 按修改记录恢复 demand_plan_data 至该条快照，并将同业务行上较新日志标为失效（不删记录）
     */
    @PostMapping("/change-data/log/restore")
    public Result<?> restoreChangeDataLog(@RequestBody Map<String, Object> body) {
        try {
            if (body == null) {
                return Result.error("请求体不能为空");
            }
            Object idObj = body.get("id");
            Long id = null;
            if (idObj instanceof Number) {
                id = ((Number) idObj).longValue();
            } else if (idObj != null) {
                String s = String.valueOf(idObj).trim();
                if (!s.isEmpty()) {
                    id = Long.parseLong(s);
                }
            }
            if (id == null) {
                return Result.error("请传入有效的日志 id");
            }
            Map<String, Object> data = demandPlanService.restoreFromChangeDataLog(id);
            return Result.success("恢复成功", data);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return Result.error(ex.getMessage());
        } catch (Exception e) {
            log.error("变更数据按日志恢复失败", e);
            return Result.error("恢复失败: " + e.getMessage());
        }
    }

    /**
     * 单元格备注列表（按时间倒序）
     */
    @GetMapping("/cell-note/list")
    public Result<?> listCellNotes(@RequestParam Map<String, Object> params) {
        try {
            List<Map<String, Object>> list = demandPlanService.listCellNotes(params);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("单元格备注列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 备注存在键（用于前端 cell 小角标）
     */
    @GetMapping("/cell-note/keys")
    public Result<?> listCellNoteKeys(@RequestParam(value = "startYear", required = false) Integer startYear,
                                      @RequestParam(value = "endYear", required = false) Integer endYear,
                                      @RequestParam(value = "year", required = false) Integer year) {
        try {
            Integer sy = startYear != null ? startYear : year;
            Integer ey = endYear != null ? endYear : year;
            List<Map<String, Object>> list = demandPlanService.listCellNoteKeys(sy, ey);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("备注存在键查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 新增单元格备注
     */
    @PostMapping("/cell-note/add")
    public Result<?> addCellNote(@RequestBody Map<String, Object> payload) {
        try {
            Map<String, Object> result = demandPlanService.addCellNote(payload);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("新增单元格备注失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 删除单元格备注
     */
    @DeleteMapping("/cell-note/delete")
    public Result<?> deleteCellNote(@RequestParam(value = "id", required = false) Long id) {
        try {
            boolean ok = demandPlanService.deleteCellNote(id);
            return Result.success(ok ? "删除成功" : "未删除", Map.of("deleted", ok));
        } catch (Exception e) {
            log.error("删除单元格备注失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    /**
     * 删除项目：按年份 + 项目列表（项目名称、项目代码）删除
     *
     * @param requestBody { projects: [{ 项目名称, 项目代码 }], year: "2026" }
     */
    @DeleteMapping("/projects")
    public Result<?> deleteProjects(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projects = (List<Map<String, Object>>) requestBody.get("projects");
            Object yearObj = requestBody.get("year");
            if (projects == null || projects.isEmpty()) {
                return Result.error("项目列表不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanService.deleteProjects(projects, year);
            return Result.success("删除成功", result);
        } catch (Exception e) {
            log.error("需求计划删除项目失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    // ========== 页面说明书（首图 + pptx 落盘，再次上传覆盖）==========

    /**
     * 页面说明书：是否已有首图 / pptx 及缓存版本号
     */
    @GetMapping("/page-manual/meta")
    public Result<Map<String, Object>> pageManualMeta() {
        try {
            return Result.success("查询成功", demandPlanPageManualService.getMeta());
        } catch (Exception e) {
            log.error("页面说明书元信息查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 上传首图（覆盖旧文件）
     */
    @PostMapping("/page-manual/upload-cover")
    public Result<Map<String, Object>> pageManualUploadCover(@RequestParam("file") MultipartFile file) {
        try {
            Map<String, Object> meta = demandPlanPageManualService.saveCover(file);
            return Result.success("上传成功", meta);
        } catch (Exception e) {
            log.error("页面说明书首图上传失败", e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }

    /**
     * 上传 pptx（覆盖旧文件）
     */
    @PostMapping("/page-manual/upload-pptx")
    public Result<Map<String, Object>> pageManualUploadPptx(@RequestParam("file") MultipartFile file) {
        try {
            Map<String, Object> meta = demandPlanPageManualService.savePptx(file);
            return Result.success("上传成功", meta);
        } catch (Exception e) {
            log.error("页面说明书 pptx 上传失败", e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }

    /**
     * 下载/预览首图
     */
    @GetMapping("/page-manual/cover")
    public void pageManualCover(HttpServletResponse response) throws IOException {
        try {
            if (!demandPlanPageManualService.hasCover()) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            byte[] data = demandPlanPageManualService.readCoverBytes();
            response.setContentType(demandPlanPageManualService.getCoverContentType());
            response.setHeader("Cache-Control", "no-store");
            response.getOutputStream().write(data);
        } catch (Exception e) {
            log.error("页面说明书首图读取失败", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 下载/预览 pptx（供前端在线预览）
     */
    @GetMapping("/page-manual/pptx")
    public void pageManualPptx(HttpServletResponse response) throws IOException {
        try {
            if (!demandPlanPageManualService.hasPptx()) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            byte[] data = demandPlanPageManualService.readPptxBytes();
            String fileName = demandPlanPageManualService.getPptxFileName();
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.presentationml.presentation");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "no-store");
            response.getOutputStream().write(data);
        } catch (Exception e) {
            log.error("页面说明书 pptx 读取失败", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    // ========== 良率（demandPlan 良率 Tab）==========

    /**
     * 良率列表：按年份查询
     *
     * @param year 年份（可选）
     * @return 良率列表
     */
    @GetMapping("/yield/list")
    public Result<?> yieldList(@RequestParam(value = "year", required = false) Integer year,
                               @RequestParam(value = "startYear", required = false) Integer startYear,
                               @RequestParam(value = "endYear", required = false) Integer endYear) {
        try {
            if (year != null) {
                List<Map<String, Object>> list = demandPlanYieldService.listByYear(year);
                return Result.success("查询成功", list);
            }
            if (startYear == null || endYear == null) {
                return Result.success("查询成功", List.of());
            }
            List<Map<String, Object>> list = demandPlanYieldService.listByYearRange(startYear, endYear);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("良率列表查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    /**
     * 良率批量新增（仅新增，不修改）
     *
     * @param requestBody { data: [...], year: "2026" }
     */
    @PostMapping("/yield/save")
    public Result<?> yieldSave(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            if (dataList == null || dataList.isEmpty()) {
                return Result.error("数据不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanYieldService.saveBatch(dataList, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("良率保存失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 良率批量修改（仅更新传入行，按 id 定位）
     *
     * @param requestBody { data: [...], year: "2026" }
     */
    @PostMapping("/yield/update")
    public Result<?> yieldUpdate(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> dataList = (List<Map<String, Object>>) requestBody.get("data");
            Object yearObj = requestBody.get("year");
            if (dataList == null) {
                return Result.error("数据不能为空");
            }
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            Map<String, Object> result = demandPlanYieldService.updateBatch(dataList, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("良率修改失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 良率全部删除：删除指定年份下所有良率数据
     *
     * @param year 年份
     */
    @DeleteMapping("/yield/delete-all")
    public Result<?> yieldDeleteAll(@RequestParam(value = "year", required = false) Integer year) {
        try {
            if (year == null) {
                return Result.error("年份不能为空");
            }
            int count = demandPlanYieldService.deleteAllByYear(year);
            return Result.success("删除成功", Map.of("deleteCount", count));
        } catch (Exception e) {
            log.error("良率全部删除失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    @PostMapping("/yield/delete")
    public Result<?> yieldDelete(@RequestBody Map<String, Object> requestBody) {
        try {
            Integer year = null;
            Object yearObj = requestBody != null ? requestBody.get("year") : null;
            if (yearObj instanceof Number) {
                year = ((Number) yearObj).intValue();
            } else if (yearObj != null) {
                String s = String.valueOf(yearObj).trim();
                if (!s.isEmpty()) year = Integer.parseInt(s);
            }
            @SuppressWarnings("unchecked")
            List<Object> rawIds = requestBody != null && requestBody.get("ids") instanceof List
                    ? (List<Object>) requestBody.get("ids")
                    : Collections.emptyList();
            List<Long> ids = new ArrayList<>();
            for (Object x : rawIds) {
                if (x == null) continue;
                if (x instanceof Number) ids.add(((Number) x).longValue());
                else {
                    String s = String.valueOf(x).trim();
                    if (!s.isEmpty()) ids.add(Long.parseLong(s));
                }
            }
            Map<String, Object> data = demandPlanYieldService.deleteBatchByIds(ids, year);
            return Result.success("删除成功", data);
        } catch (Exception e) {
            log.error("良率批量删除失败", e);
            return Result.error("删除失败: " + e.getMessage());
        }
    }

    // ========== Beta~Ramp 项目标记 ==========

    @GetMapping("/beta-ramp/list")
    public Result<?> betaRampList(@RequestParam(value = "year", required = false) Integer year,
                                  @RequestParam(value = "startYear", required = false) Integer startYear,
                                  @RequestParam(value = "endYear", required = false) Integer endYear) {
        try {
            if (year != null) {
                List<Map<String, Object>> list = betaRampService.listByYear(year);
                attachDemandPlanYieldFiveKeyMatch(list, year, year);
                return Result.success("查询成功", list);
            }
            if (startYear == null || endYear == null) {
                return Result.success("查询成功", List.of());
            }
            List<Map<String, Object>> list = betaRampService.listByYearRange(startYear, endYear);
            attachDemandPlanYieldFiveKeyMatch(list, startYear, endYear);
            return Result.success("查询成功", list);
        } catch (Exception e) {
            log.error("Beta~Ramp 项目查询失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }

    @PostMapping("/beta-ramp/save")
    public Result<?> betaRampSave(@RequestBody Map<String, Object> requestBody) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projects = (List<Map<String, Object>>) requestBody.get("projects");
            Object yearObj = requestBody.get("year");
            Integer year = parseYear(yearObj);
            if (year == null) {
                return Result.error("年份不能为空");
            }
            if (projects == null) {
                projects = List.of();
            }
            Map<String, Object> result = betaRampService.saveAll(projects, year);
            return Result.success("保存成功", result);
        } catch (Exception e) {
            log.error("Beta~Ramp 项目保存失败", e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }

    /**
     * 样式化导出（后端 POI 生成）
     * request: { year: "2026", slicerLines: [...], sheets: [...] }
     */
    @PostMapping("/export-styled")
    public void exportStyled(@RequestBody Map<String, Object> requestBody, HttpServletResponse response) {
        try {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> sheets = (List<Map<String, Object>>) requestBody.get("sheets");
            @SuppressWarnings("unchecked")
            List<String> slicerLines = (List<String>) requestBody.get("slicerLines");
            if (sheets == null || sheets.isEmpty()) {
                Integer startYear = parseInt(requestBody.get("startYear"));
                Integer endYear = parseInt(requestBody.get("endYear"));
                String startMonth = s(requestBody.get("startMonth"));
                String endMonth = s(requestBody.get("endMonth"));
                @SuppressWarnings("unchecked")
                Map<String, Object> exportFilters = (Map<String, Object>) requestBody.get("exportFilters");
                String exportScope = s(requestBody.get("exportScope"));
                LocalDateTime cutoffTime = parseDateTime(requestBody.get("cutoffTime"));
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> baseRows = requestBody.get("baseRows") instanceof List
                        ? (List<Map<String, Object>>) requestBody.get("baseRows")
                        : null;
                sheets = buildExportSheetsFromConditions(startYear, endYear, startMonth, endMonth, exportFilters, exportScope, cutoffTime, baseRows);
            }
            byte[] data = demandPlanStyledExportService.exportWorkbook(sheets, slicerLines, null);
            String fileName = "投产需求计划_" + LocalDateTime.now().format(EXPORT_FILE_TIME_FORMATTER) + ".xlsx";
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.getOutputStream().write(data);
            response.getOutputStream().flush();
        } catch (Exception e) {
            log.error("需求计划样式导出失败", e);
            try {
                response.setStatus(500);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":500,\"message\":\"导出失败: " + e.getMessage() + "\"}");
            } catch (Exception ignore) {}
        }
    }

    /** 与前端表头筛选「空白」占位一致 */
    private static final String DETAIL_EMPTY_FILTER_KEY = "__EMPTY__";
    /** 导出数据全量项目区间（仅表头受月份范围影响） */
    private static final int EXPORT_DATA_MIN_YEAR = 2000;
    private static final int EXPORT_DATA_MAX_YEAR = 2100;

    private List<Map<String, Object>> buildExportSheetsFromConditions(Integer startYear, Integer endYear, String startMonth, String endMonth, Map<String, Object> exportFilters, String exportScope, LocalDateTime cutoffTime, List<Map<String, Object>> baseRowsOverride) {
        if (startYear == null || endYear == null) {
            throw new IllegalArgumentException("导出失败：缺少年份范围条件");
        }
        boolean detailFilteredScope = "detailFiltered".equalsIgnoreCase(exportScope);
        // 与前端 CHANGE_DATA_DATE_LABELS 一致：优先按月份范围生成周列（表头与汇总用）
        List<String> dateKeys = buildWeeklyLabelsForMonthRangeOrYearRange(startYear, endYear, startMonth, endMonth);
        List<String> monthKeys = collectMonthKeys(dateKeys);

        // 全量拉取项目明细（不受当前年月范围限制），全局筛选由 exportFilters.filterConditions 在后端完成（与页面多列 AND 一致）
        List<Map<String, Object>> detailAll = (baseRowsOverride != null && !baseRowsOverride.isEmpty())
                ? new ArrayList<>(baseRowsOverride)
                : demandPlanService.listByYearRange(EXPORT_DATA_MIN_YEAR, EXPORT_DATA_MAX_YEAR, null, null);
        if (cutoffTime != null) {
            detailAll = rollbackDemandPlanRowsToCutoff(detailAll, EXPORT_DATA_MIN_YEAR, EXPORT_DATA_MAX_YEAR, cutoffTime);
        }
        List<Map<String, Object>> baseFiltered = detailFilteredScope
                ? applyGlobalFilters(detailAll, parseFilterConditions(exportFilters))
                : detailAll;

        List<Map<String, Object>> betaProjects = betaRampService.listByYearRange(EXPORT_DATA_MIN_YEAR, EXPORT_DATA_MAX_YEAR);
        Set<String> betaKeys = new HashSet<>();
        for (Map<String, Object> p : betaProjects) betaKeys.add(makeProjectKey(p));

        List<Map<String, Object>> detailRows = new ArrayList<>();
        List<Map<String, Object>> betaRows = new ArrayList<>();
        for (Map<String, Object> row : baseFiltered) {
            if (betaKeys.contains(makeProjectKey(row))) betaRows.add(row);
            else detailRows.add(row);
        }

        Map<String, List<String>> detailSlicers = detailFilteredScope ? parseStringListMap(exportFilters, "detailSlicers") : Collections.emptyMap();
        Map<String, List<String>> detailHeaderFilters = detailFilteredScope ? parseStringListMap(exportFilters, "detailHeaderFilters") : Collections.emptyMap();
        Map<String, List<String>> yieldSlicers = detailFilteredScope ? detailSlicers : Collections.emptyMap();
        Map<String, List<String>> summaryHeaderFilters = detailFilteredScope ? Collections.emptyMap() : parseStringListMap(exportFilters, "summaryHeaderFilters");
        Map<String, List<String>> summaryMonthlyHeaderFilters = detailFilteredScope ? Collections.emptyMap() : parseStringListMap(exportFilters, "summaryMonthlyHeaderFilters");
        Map<String, List<String>> summaryIrrelevantHeaderFilters = detailFilteredScope ? Collections.emptyMap() : parseStringListMap(exportFilters, "summaryIrrelevantHeaderFilters");
        Map<String, List<String>> yieldHeaderFilters = detailFilteredScope ? Collections.emptyMap() : parseStringListMap(exportFilters, "yieldHeaderFilters");

        List<Map<String, Object>> detailFilteredRows = applyHeaderFilters(applySlicers(detailRows, detailSlicers), detailHeaderFilters);
        List<Map<String, Object>> betaFilteredRows = applyHeaderFilters(applySlicers(betaRows, detailSlicers), detailHeaderFilters);
        List<Map<String, Object>> scopedBaseRows = new ArrayList<>(detailFilteredRows.size() + betaFilteredRows.size());
        scopedBaseRows.addAll(detailFilteredRows);
        scopedBaseRows.addAll(betaFilteredRows);

        List<Map<String, Object>> detailOut = sortRows(dupList(detailFilteredRows), detailFilteredScope ? getSortRules(exportFilters, "detail") : Collections.emptyList());
        List<Map<String, Object>> betaOut = sortRows(dupList(betaFilteredRows), detailFilteredScope ? getSortRules(exportFilters, "detail") : Collections.emptyList());
        applyDetailWeeklyCellBg(detailOut, dateKeys);
        applyDetailWeeklyCellBg(betaOut, dateKeys);

        // 核心口径：先按「投产明细」条件筛出基础明细，再基于该结果计算其他所有 sheet
        List<Map<String, Object>> summaryWeeklyRows = sortRows(dupList(applyHeaderFilters(buildSummaryWeekly(scopedBaseRows, dateKeys), summaryHeaderFilters)), getSortRules(exportFilters, "summary"));
        List<Map<String, Object>> summaryMonthlyRows = sortRows(dupList(applyHeaderFilters(buildSummaryMonthly(scopedBaseRows, dateKeys), summaryMonthlyHeaderFilters)), getSortRules(exportFilters, "summaryMonthly"));
        List<Map<String, Object>> summaryIrrelevantRows = sortRows(dupList(applyHeaderFilters(buildSummaryIrrelevantRows(scopedBaseRows, dateKeys), summaryIrrelevantHeaderFilters)), getSortRules(exportFilters, "summaryIrrelevant"));

        List<Map<String, Object>> yieldRows = demandPlanYieldService.listByYearRange(EXPORT_DATA_MIN_YEAR, EXPORT_DATA_MAX_YEAR);
        List<Map<String, Object>> yieldFiltered = detailFilteredScope
                ? filterYieldByDetailScope(yieldRows, scopedBaseRows)
                : yieldRows;
        List<Map<String, Object>> yieldOut = sortRows(dupList(applyHeaderFilters(applySlicers(yieldFiltered, yieldSlicers), yieldHeaderFilters)), getSortRules(exportFilters, "yield"));

        injectNumericRowTotal(detailOut, dateKeys);
        injectNumericRowTotal(betaOut, dateKeys);
        injectNumericRowTotal(summaryWeeklyRows, dateKeys);
        injectNumericRowTotal(summaryMonthlyRows, monthKeys);

        List<Map<String, Object>> detailColumns = buildDetailColumns(dateKeys);
        List<Map<String, Object>> yieldColumns = buildYieldColumns(dateKeys);
        List<Map<String, Object>> summaryWeeklyColumns = buildSummaryWeeklyColumns(dateKeys);
        List<Map<String, Object>> summaryMonthlyColumns = buildSummaryMonthlyColumns(dateKeys);

        List<Map<String, Object>> out = new ArrayList<>();
        out.add(sheet("投产明细", detailColumns, detailOut));
        out.add(sheet("Beta~Ramp项目", detailColumns, betaOut));
        out.add(sheet("投产汇总-周", summaryWeeklyColumns, summaryWeeklyRows));
        out.add(sheet("项目投产汇总-月度", summaryMonthlyColumns, summaryMonthlyRows));
        out.add(sheet("总结", buildSummaryIrrelevantColumns(dateKeys), summaryIrrelevantRows));
        out.add(sheet("良率", yieldColumns, yieldOut));
        return out;
    }

    private List<Map<String, Object>> rollbackDemandPlanRowsToCutoff(List<Map<String, Object>> rows, Integer startYear, Integer endYear, LocalDateTime cutoffTime) {
        if (rows == null || rows.isEmpty() || cutoffTime == null) return rows;
        List<DemandPlanChangeDataLog> logs = demandPlanChangeDataLogMapper.selectAfterTime(startYear, endYear, cutoffTime);
        if (logs == null || logs.isEmpty()) return rows;
        Map<String, Map<String, Object>> rowByKey = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) rowByKey.put(makeRowItemKey(row), row);
        for (DemandPlanChangeDataLog logEntity : logs) {
            String key = makeRowItemKey(logEntity);
            if ("INSERT".equalsIgnoreCase(logEntity.getChangeType())) {
                if (isEmptyJsonObject(logEntity.getPeriodBefore())) {
                    rowByKey.remove(key);
                    continue;
                }
            }
            Map<String, Object> beforePeriod = parseJsonMap(logEntity.getPeriodBefore());
            Map<String, Object> row = rowByKey.get(key);
            if (row == null) {
                row = new LinkedHashMap<>();
                row.put("year", logEntity.getYear());
                row.put("PC", logEntity.getPc());
                row.put("产品组", logEntity.getProductGroup());
                row.put("PM", logEntity.getPm());
                row.put("项目名称", logEntity.getProjectName());
                row.put("项目代码", logEntity.getProjectCode());
                row.put("厂区", logEntity.getSite());
                row.put("线别", logEntity.getLineType());
                row.put("制程", logEntity.getProcess());
                row.put("制程周期", logEntity.getProcessCycle());
                row.put("Item", logEntity.getItem());
                rowByKey.put(key, row);
            }
            List<String> changedKeys = parseStringArray(logEntity.getChangedPeriodKeys());
            for (String periodKey : changedKeys) {
                Object beforeVal = beforePeriod.get(periodKey);
                row.put(periodKey, beforeVal == null ? "" : String.valueOf(beforeVal));
            }
        }
        return new ArrayList<>(rowByKey.values());
    }

    private static Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.trim().isEmpty()) return Collections.emptyMap();
        try {
            Map<String, Object> out = JSON.readValue(json, new TypeReference<Map<String, Object>>() {});
            return out == null ? Collections.emptyMap() : out;
        } catch (Exception ignore) {
            return Collections.emptyMap();
        }
    }

    private static List<String> parseStringArray(String jsonArray) {
        if (jsonArray == null || jsonArray.trim().isEmpty()) return Collections.emptyList();
        try {
            List<String> out = JSON.readValue(jsonArray, new TypeReference<List<String>>() {});
            return out == null ? Collections.emptyList() : out;
        } catch (Exception ignore) {
            return Collections.emptyList();
        }
    }

    private static boolean isEmptyJsonObject(String json) {
        String s = json == null ? "" : json.trim();
        return s.isEmpty() || "{}".equals(s);
    }

    private static String makeRowItemKey(DemandPlanChangeDataLog e) {
        return String.join("\t",
                String.valueOf(e.getYear()), s(e.getPc()), s(e.getProductGroup()), s(e.getPm()),
                s(e.getProjectName()), s(e.getProjectCode()), s(e.getSite()), s(e.getLineType()),
                s(e.getProcess()), s(e.getProcessCycle()), s(e.getItem()));
    }

    private static String makeRowItemKey(Map<String, Object> row) {
        return String.join("\t",
                s(row.get("year")), s(row.get("PC")), s(row.get("产品组")), s(row.get("PM")),
                s(row.get("项目名称")), s(row.get("项目代码")), s(row.get("厂区")), s(row.get("线别")),
                s(row.get("制程")), s(row.get("制程周期")), s(row.get("Item")));
    }

    /** 避免对同一列表多次排序/筛选时相互影响 */
    private static List<Map<String, Object>> dupList(List<Map<String, Object>> rows) {
        List<Map<String, Object>> copy = new ArrayList<>();
        for (Map<String, Object> r : rows) copy.add(new LinkedHashMap<>(r));
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parseFilterConditions(Map<String, Object> exportFilters) {
        if (exportFilters == null) return Collections.emptyList();
        Object o = exportFilters.get("filterConditions");
        if (!(o instanceof List)) return Collections.emptyList();
        List<?> raw = (List<?>) o;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : raw) {
            if (item instanceof Map) out.add((Map<String, Object>) item);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<String>> parseStringListMap(Map<String, Object> exportFilters, String key) {
        if (exportFilters == null) return Collections.emptyMap();
        Object o = exportFilters.get(key);
        if (!(o instanceof Map)) return Collections.emptyMap();
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : ((Map<String, Object>) o).entrySet()) {
            if (e.getValue() instanceof List) {
                List<?> L = (List<?>) e.getValue();
                List<String> sl = new ArrayList<>();
                for (Object x : L) sl.add(x == null ? "" : String.valueOf(x));
                out.put(e.getKey(), sl);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> getSortRules(Map<String, Object> exportFilters, String tab) {
        if (exportFilters == null) return Collections.emptyList();
        Object tsr = exportFilters.get("tabSortRules");
        if (!(tsr instanceof Map)) return Collections.emptyList();
        Object rules = ((Map<String, Object>) tsr).get(tab);
        if (!(rules instanceof List)) return Collections.emptyList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : (List<?>) rules) {
            if (item instanceof Map) out.add((Map<String, Object>) item);
        }
        return out;
    }

    private static List<Map<String, Object>> applyGlobalFilters(List<Map<String, Object>> rows, List<Map<String, Object>> conditions) {
        if (conditions == null || conditions.isEmpty()) return rows;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            boolean ok = true;
            for (Map<String, Object> c : conditions) {
                String col = s(c.get("column"));
                String kw = s(c.get("keyword"));
                if (col.isEmpty() || kw.isEmpty()) continue;
                Object v = row.get(col);
                if (v == null || s(v).isEmpty()) {
                    ok = false;
                    break;
                }
                if (!s(v).toLowerCase().contains(kw.toLowerCase())) {
                    ok = false;
                    break;
                }
            }
            if (ok) out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> applySlicers(List<Map<String, Object>> rows, Map<String, List<String>> slicers) {
        if (slicers == null || slicers.isEmpty()) return rows;
        List<Map<String, Object>> out = rows;
        for (Map.Entry<String, List<String>> e : slicers.entrySet()) {
            List<String> sel = e.getValue();
            if (sel == null || sel.isEmpty()) continue;
            Set<String> set = new HashSet<>(sel);
            String key = e.getKey();
            List<Map<String, Object>> next = new ArrayList<>();
            for (Map<String, Object> row : out) {
                if (set.contains(s(row.get(key)))) next.add(row);
            }
            out = next;
        }
        return out;
    }

    private static List<Map<String, Object>> applyHeaderFilters(List<Map<String, Object>> rows, Map<String, List<String>> allowedMap) {
        if (allowedMap == null || allowedMap.isEmpty()) return rows;
        List<Map<String, Object>> out = rows;
        for (Map.Entry<String, List<String>> e : allowedMap.entrySet()) {
            String prop = e.getKey();
            List<String> allowed = e.getValue();
            if (allowed == null || allowed.isEmpty()) continue;
            Set<String> set = new HashSet<>(allowed);
            List<Map<String, Object>> next = new ArrayList<>();
            for (Map<String, Object> row : out) {
                if (set.contains(toFilterKey(row.get(prop)))) next.add(row);
            }
            out = next;
        }
        return out;
    }

    private static String toFilterKey(Object cellVal) {
        if (cellVal == null || s(cellVal).isEmpty()) return DETAIL_EMPTY_FILTER_KEY;
        return s(cellVal);
    }

    private static List<Map<String, Object>> sortRows(List<Map<String, Object>> rows, List<Map<String, Object>> rules) {
        if (rules == null || rules.isEmpty()) return rows;
        rows.sort((a, b) -> {
            for (Map<String, Object> rule : rules) {
                String col = s(rule.get("column"));
                if (col.isEmpty()) continue;
                String order = s(rule.get("order"));
                if (order.isEmpty()) order = "asc";
                int cmp = compareCell(a.get(col), b.get(col));
                if (cmp != 0) return "desc".equalsIgnoreCase(order) ? -cmp : cmp;
            }
            return 0;
        });
        return rows;
    }

    private static int compareCell(Object va, Object vb) {
        boolean emptyA = va == null || s(va).isEmpty();
        boolean emptyB = vb == null || s(vb).isEmpty();
        if (emptyA && emptyB) return 0;
        if (emptyA) return 1;
        if (emptyB) return -1;
        try {
            double na = Double.parseDouble(s(va).replace(",", ""));
            double nb = Double.parseDouble(s(vb).replace(",", ""));
            return Double.compare(na, nb);
        } catch (Exception e) {
            return s(va).compareTo(s(vb));
        }
    }

    private static Map<String, Object> sheet(String name, List<Map<String, Object>> columns, List<Map<String, Object>> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("columns", columns);
        m.put("rows", rows);
        return m;
    }

    /** 与前端 getRowTotalByLabels：对给定列 key 求和写入 __row_total */
    private static void injectNumericRowTotal(List<Map<String, Object>> rows, List<String> valueKeys) {
        if (rows == null || valueKeys == null) return;
        for (Map<String, Object> row : rows) {
            double sum = 0;
            for (String k : valueKeys) sum += num(row.get(k));
            row.put("__row_total", sum);
        }
    }

    private static List<Map<String, Object>> buildDetailColumns(List<String> dateKeys) {
        List<Map<String, Object>> cols = new ArrayList<>();
        cols.add(col("PC", "PC", 100));
        cols.add(col("产品组", "产品组", 100));
        cols.add(col("PM", "PM", 100));
        cols.add(col("项目名称", "项目名称", 220));
        cols.add(col("项目代码", "项目代码", 120));
        cols.add(col("厂区", "厂区", 90));
        cols.add(col("线别", "线别", 90));
        cols.add(col("制程", "制程", 120));
        cols.add(col("制程周期", "制程周期", 100));
        cols.add(col("Item", "Item", 180));
        cols.add(col("__row_total", "汇总", 100));
        for (String d : dateKeys) cols.add(col(d, dateColumnDisplayLabel(d), 88));
        return cols;
    }

    private static List<Map<String, Object>> buildYieldColumns(List<String> dateKeys) {
        List<Map<String, Object>> cols = new ArrayList<>();
        cols.add(col("PC", "PC", 100));
        cols.add(col("产品组", "产品组", 100));
        cols.add(col("PM", "PM", 100));
        cols.add(col("项目名称", "项目名称", 220));
        cols.add(col("项目代码", "项目代码", 120));
        cols.add(col("厂区", "厂区", 90));
        cols.add(col("线别", "线别", 90));
        cols.add(col("制程", "制程", 120));
        cols.add(col("制程周期", "制程周期", 100));
        cols.add(col("Item", "Item", 140));
        cols.add(col("AVG", "AVG", 88));
        for (String d : dateKeys) cols.add(col(d, dateColumnDisplayLabel(d), 88));
        return cols;
    }

    private static List<Map<String, Object>> buildSummaryWeeklyColumns(List<String> dateKeys) {
        List<Map<String, Object>> cols = new ArrayList<>();
        cols.add(col("厂区", "厂区", 90));
        cols.add(col("线别", "线别", 90));
        cols.add(col("制程", "制程", 120));
        cols.add(col("Item", "Item", 140));
        cols.add(col("__row_total", "汇总", 100));
        for (String d : dateKeys) cols.add(col(d, dateColumnDisplayLabel(d), 88));
        return cols;
    }

    private static List<Map<String, Object>> buildSummaryMonthlyColumns(List<String> dateKeys) {
        List<Map<String, Object>> cols = new ArrayList<>();
        cols.add(col("厂区", "厂区", 90));
        cols.add(col("线别", "线别", 90));
        cols.add(col("项目名称", "项目名称", 220));
        cols.add(col("制程", "制程", 120));
        cols.add(col("__row_total", "汇总", 100));
        for (String m : collectMonthKeys(dateKeys)) cols.add(col(m, monthKeyToYyMdHeader(m), 88));
        return cols;
    }

    private static List<Map<String, Object>> buildSummaryIrrelevantColumns(List<String> dateKeys) {
        List<Map<String, Object>> cols = new ArrayList<>();
        cols.add(col("product_link", "产品组", 140));
        cols.add(col("厂别+线别+制程", "厂别+线别+制程", 240));
        cols.add(col("rowType", "", 120));
        cols.add(col("__row_total", "汇总", 100));
        for (String d : dateKeys) cols.add(col(d, dateColumnDisplayLabel(d), 88));
        return cols;
    }

    private static List<Map<String, Object>> buildSummaryWeekly(List<Map<String, Object>> detailRows, List<String> dateKeys) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> r : detailRows) {
            String key = s(r.get("厂区")) + "\t" + s(r.get("线别")) + "\t" + s(r.get("制程")) + "\t" + s(r.get("Item"));
            Map<String, Object> row = grouped.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("厂区", s(r.get("厂区")));
                m.put("线别", s(r.get("线别")));
                m.put("制程", s(r.get("制程")));
                m.put("Item", s(r.get("Item")));
                for (String d : dateKeys) m.put(d, 0d);
                return m;
            });
            for (String d : dateKeys) row.put(d, num(row.get(d)) + num(r.get(d)));
        }
        return new ArrayList<>(grouped.values());
    }

    private static List<Map<String, Object>> buildSummaryMonthly(List<Map<String, Object>> detailRows, List<String> dateKeys) {
        List<String> monthKeys = collectMonthKeys(dateKeys);
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> r : detailRows) {
            String key = s(r.get("厂区")) + "\t" + s(r.get("线别")) + "\t" + s(r.get("项目名称")) + "\t" + s(r.get("制程"));
            Map<String, Object> row = grouped.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("厂区", s(r.get("厂区")));
                m.put("线别", s(r.get("线别")));
                m.put("项目名称", s(r.get("项目名称")));
                m.put("制程", s(r.get("制程")));
                for (String mk : monthKeys) m.put(mk, 0d);
                return m;
            });
            for (String d : dateKeys) {
                String mk = dateToMonthKey(d);
                row.put(mk, num(row.get(mk)) + num(r.get(d)));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private static List<Map<String, Object>> buildSummaryIrrelevantRows(List<Map<String, Object>> detailRows, List<String> weekLabels) {
        class Agg {
            String productLink;
            String keyLabel;
            Map<String, Double> planByWeek = new LinkedHashMap<>();
            Map<String, Double> realByWeek = new LinkedHashMap<>();
            boolean hasAny = false;
        }
        Map<String, Agg> map = new LinkedHashMap<>();
        for (Map<String, Object> row : detailRows) {
            String productGroup = s(row.get("产品组"));
            String productLink = "相干".equals(productGroup) ? "相干" : "非相干";
            String keyLabel = (s(row.get("厂区")) + " " + s(row.get("线别")) + " " + s(row.get("制程"))).trim();
            String key = productLink + "\t" + keyLabel;
            Agg agg = map.computeIfAbsent(key, k -> {
                Agg a = new Agg();
                a.productLink = productLink;
                a.keyLabel = keyLabel;
                for (String w : weekLabels) {
                    a.planByWeek.put(w, 0d);
                    a.realByWeek.put(w, 0d);
                }
                return a;
            });
            String item = s(row.get("Item"));
            if ("Plan Input".equals(item) || "Real Input".equals(item)) agg.hasAny = true;
            for (String w : weekLabels) {
                double n = num(row.get(w));
                if ("Plan Input".equals(item)) agg.planByWeek.put(w, agg.planByWeek.get(w) + n);
                else if ("Real Input".equals(item)) agg.realByWeek.put(w, agg.realByWeek.get(w) + n);
            }
        }

        List<Agg> all = new ArrayList<>();
        for (Agg a : map.values()) if (a.hasAny) all.add(a);
        all.sort((a, b) -> {
            int pa = "非相干".equals(a.productLink) ? 0 : 1;
            int pb = "非相干".equals(b.productLink) ? 0 : 1;
            if (pa != pb) return Integer.compare(pa, pb);
            return a.keyLabel.compareTo(b.keyLabel);
        });

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Agg a : all) {
            Map<String, Object> planRow = new LinkedHashMap<>();
            planRow.put("product_link", a.productLink);
            planRow.put("厂别+线别+制程", a.keyLabel);
            planRow.put("rowType", "Plan Input");
            double planSum = 0;
            for (String w : weekLabels) {
                double v = a.planByWeek.get(w);
                planRow.put(w, v);
                planSum += v;
            }
            planRow.put("__row_total", planSum);
            rows.add(planRow);

            Map<String, Object> realRow = new LinkedHashMap<>();
            realRow.put("product_link", a.productLink);
            realRow.put("厂别+线别+制程", a.keyLabel);
            realRow.put("rowType", "Real Input");
            double realSum = 0;
            for (String w : weekLabels) {
                double v = a.realByWeek.get(w);
                realRow.put(w, v);
                realSum += v;
            }
            realRow.put("__row_total", realSum);
            rows.add(realRow);

            Map<String, Object> rateRow = new LinkedHashMap<>();
            rateRow.put("product_link", a.productLink);
            rateRow.put("厂别+线别+制程", a.keyLabel);
            rateRow.put("rowType", "input 达成");
            rateRow.put("__row_total", "-");
            for (String w : weekLabels) {
                double p = a.planByWeek.get(w);
                double r = a.realByWeek.get(w);
                rateRow.put(w, p > 0 ? (int) Math.round((r / p) * 100) : 0);
            }
            rows.add(rateRow);
        }
        return rows;
    }

    /**
     * 与前端 buildWeeklyLabelsByYears：每年 12 个月 × 每周四列（1/8/15/22）
     */
    private static List<String> buildWeeklyLabelsForYearRange(int startYear, int endYear) {
        int from = Math.min(startYear, endYear);
        int to = Math.max(startYear, endYear);
        List<String> labels = new ArrayList<>();
        for (int y = from; y <= to; y++) {
            for (int m = 1; m <= 12; m++) {
                labels.add(y + "/" + m + "/1");
                labels.add(y + "/" + m + "/8");
                labels.add(y + "/" + m + "/15");
                labels.add(y + "/" + m + "/22");
            }
        }
        return labels;
    }

    /**
     * 优先按月份范围生成周列（YYYY-MM），失败时回退到年份范围
     */
    private static List<String> buildWeeklyLabelsForMonthRangeOrYearRange(int startYear, int endYear, String startMonth, String endMonth) {
        int[] start = parseYearMonth(startMonth);
        int[] end = parseYearMonth(endMonth);
        if (start == null || end == null) {
            return buildWeeklyLabelsForYearRange(startYear, endYear);
        }
        int sy = start[0], sm = start[1];
        int ey = end[0], em = end[1];
        if (sy > ey || (sy == ey && sm > em)) {
            int ty = sy, tm = sm;
            sy = ey; sm = em;
            ey = ty; em = tm;
        }
        List<String> labels = new ArrayList<>();
        int y = sy;
        int m = sm;
        while (y < ey || (y == ey && m <= em)) {
            labels.add(y + "/" + m + "/1");
            labels.add(y + "/" + m + "/8");
            labels.add(y + "/" + m + "/15");
            labels.add(y + "/" + m + "/22");
            m++;
            if (m > 12) {
                m = 1;
                y++;
            }
        }
        return labels;
    }

    private static int[] parseYearMonth(String ym) {
        if (ym == null) return null;
        String s = ym.trim();
        if (s.isEmpty()) return null;
        String[] p = s.replace("/", "-").split("-");
        if (p.length < 2) return null;
        int y = toInt(p[0]);
        int m = toInt(p[1]);
        if (y <= 0 || m < 1 || m > 12) return null;
        return new int[] { y, m };
    }

    /** 与前端 getDateColumnDisplayLabel：YY/M/D，如 2026/1/1 -> 26/1/1 */
    private static String dateColumnDisplayLabel(String fullLabel) {
        if (fullLabel == null || fullLabel.isEmpty()) return "";
        String s = fullLabel.trim();
        String[] parts = s.split("/");
        if (parts.length < 3) return s;
        String yy = parts[0].length() >= 2 ? parts[0].substring(parts[0].length() - 2) : parts[0];
        int mo = toInt(parts[1]);
        int day = toInt(parts[2]);
        return yy + "/" + mo + "/" + day;
    }

    /** 与前端 getMonthlyColumnDisplayLabel：月度列 YYYY/M 锚定为当月 1 日，表头与周列同为 YY/M/D（如 2026/1 -> 26/1/1） */
    private static String monthKeyToYyMdHeader(String monthKey) {
        if (monthKey == null || monthKey.isEmpty()) return "";
        String[] p = monthKey.split("/");
        if (p.length >= 2) {
            return dateColumnDisplayLabel(p[0].trim() + "/" + toInt(p[1]) + "/1");
        }
        return monthKey;
    }

    private static List<String> collectMonthKeys(List<String> dateKeys) {
        Set<String> set = new HashSet<>();
        for (String d : dateKeys) set.add(dateToMonthKey(d));
        List<String> out = new ArrayList<>(set);
        out.sort(Comparator.comparing(LPlanDemandPlanController::monthSortKey));
        return out;
    }

    private static String monthSortKey(String mk) {
        String[] p = mk.split("/");
        if (p.length < 2) return mk;
        return String.format("%04d%02d", toInt(p[0]), toInt(p[1]));
    }

    private static String dateToMonthKey(String d) {
        String[] p = d.split("/");
        if (p.length < 2) return d;
        return toInt(p[0]) + "/" + toInt(p[1]);
    }

    private static int toInt(String s) {
        try { return Integer.parseInt(String.valueOf(s).trim()); } catch (Exception e) { return 0; }
    }

    private static double num(Object v) {
        if (v == null) return 0d;
        try { return Double.parseDouble(String.valueOf(v).replace(",", "").trim()); } catch (Exception e) { return 0d; }
    }

    private static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static Map<String, Object> col(String prop, String label, int width) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("prop", prop);
        c.put("label", label);
        c.put("width", width);
        return c;
    }

    private static String makeProjectKey(Map<String, Object> row) {
        return String.join("\t",
                s(row.get("PC")), s(row.get("产品组")), s(row.get("PM")),
                s(row.get("项目名称")), s(row.get("项目代码")),
                s(row.get("厂区")), s(row.get("线别")), s(row.get("制程")));
    }

    private static List<Map<String, Object>> filterYieldByDetailScope(List<Map<String, Object>> yieldRows, List<Map<String, Object>> scopedDetailRows) {
        if (yieldRows == null || yieldRows.isEmpty() || scopedDetailRows == null || scopedDetailRows.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> scopedKeys = new HashSet<>();
        for (Map<String, Object> row : scopedDetailRows) {
            scopedKeys.add(DemandPlanYieldMatchKeys.buildKey(row));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : yieldRows) {
            String key = DemandPlanYieldMatchKeys.buildKey(row);
            if (scopedKeys.contains(key)) out.add(row);
        }
        return out;
    }

    private static void applyDetailWeeklyCellBg(List<Map<String, Object>> rows, List<String> weekLabels) {
        if (rows == null || rows.isEmpty() || weekLabels == null || weekLabels.isEmpty()) return;
        for (Map<String, Object> row : rows) {
            String item = s(row.get("Item")).replace(" ", "").toLowerCase();
            Map<String, String> periodSrc = new LinkedHashMap<>();
            Object srcObj = row.get("_period_cell_source");
            if (srcObj instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) srcObj).entrySet()) {
                    String k = e.getKey() == null ? "" : String.valueOf(e.getKey()).trim();
                    String v = e.getValue() == null ? "" : String.valueOf(e.getValue()).trim().toLowerCase();
                    if (!k.isEmpty()) periodSrc.put(k, v);
                }
            }
            Map<String, Object> cellBg = new LinkedHashMap<>();
            for (String week : weekLabels) {
                String val = s(row.get(week));
                if (val.isEmpty()) {
                    if ("planoutput".equals(item)) cellBg.put(week, "#E0E0E0");
                    continue;
                }
                String src = periodSrc.get(week);
                if (!"manual".equals(src) && !"formula".equals(src)) {
                    if ("planoutput".equals(item)) src = "formula";
                    else if ("planinput".equals(item) || "realinput".equals(item)) src = "manual";
                    else src = "manual";
                }
                cellBg.put(week, "formula".equals(src) ? "#D6F0FF" : "#FFF7D6");
            }
            row.put("__cellBg", cellBg);
        }
    }

    private static Integer parseYear(Object yearObj) {
        if (yearObj == null) return null;
        if (yearObj instanceof Integer) return (Integer) yearObj;
        if (yearObj instanceof String) {
            String s = ((String) yearObj).trim();
            if (s.isEmpty()) return null;
            return Integer.parseInt(s);
        }
        return null;
    }

    private static Integer parseInt(Object value) {
        if (value == null) return null;
        if (value instanceof Integer) return (Integer) value;
        try {
            String s = String.valueOf(value).trim();
            if (s.isEmpty()) return null;
            return Integer.parseInt(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalDateTime parseDateTime(Object value) {
        if (value == null) return null;
        if (value instanceof LocalDateTime) return (LocalDateTime) value;
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return null;
        try {
            return OffsetDateTime.parse(text).toLocalDateTime();
        } catch (Exception ignore) {}
        try {
            return LocalDateTime.parse(text.replace(" ", "T"));
        } catch (Exception ignore) {
            return null;
        }
    }
}
