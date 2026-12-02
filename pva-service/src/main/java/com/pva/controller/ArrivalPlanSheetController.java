package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.ArrivalPlanSheetService;
import com.pva.config.PvaAuthInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 到料计划（飞书在线表格）。
 *
 * <p>数据源是飞书 Sheets，后端按登录人（{@code mc}）过滤后返回，
 * 前端永远拿不到别人的行。</p>
 */
@RestController
@RequestMapping("/arrival-plan-sheet")
public class ArrivalPlanSheetController {

    private final ArrivalPlanSheetService service;

    public ArrivalPlanSheetController(ArrivalPlanSheetService service) {
        this.service = service;
    }

    /** 权限摘要：是否管理员、能看多少行。 */
    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) {
        return Result.success(service.scope(resolveMc(mc, request)));
    }

    /** 表头 + 数据（已按登录人过滤）。 */
    @GetMapping("/data")
    public Result<Map<String, Object>> data(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) throws Exception {
        return Result.success(service.sheet(resolveMc(mc, request)));
    }

    /** 导出当前表格为 xlsx（改好后可导入）。 */
    @GetMapping("/export-xlsx")
    public ResponseEntity<byte[]> exportXlsx(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request) throws Exception {
        byte[] bytes = service.exportSnapshotXlsx(resolveMc(mc, request));
        String display = "到料计划_" + com.pva.util.PvaDateTimes.nowExportStamp() + ".xlsx";
        String encoded = URLEncoder.encode(display, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"arrival-plan.xlsx\"; filename*=UTF-8''" + encoded)
                .body(bytes);
    }

    /** 导入改好的 xlsx：对比快照，新增到料行 + 时间列数量变化一起提交飞书。 */
    @PostMapping("/import-xlsx")
    public Result<Map<String, Object>> importXlsx(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要导入的 xlsx 文件");
        }
        com.pva.excel.PvaExcelBytes.requireExcelFileName(file.getOriginalFilename());
        // 浏览器上传在 DLP 环境可能是密文包装，统一走 PvaExcelBytes 解出明文 zip
        java.io.File tmp = com.pva.excel.PvaExcelBytes.createImportTempFile(file.getOriginalFilename());
        try {
            com.pva.excel.PvaExcelBytes.copyUploadToTemp(file, tmp);
            byte[] bytes = com.pva.excel.PvaExcelBytes.loadExcelBytes(tmp.toPath());
            Map<String, Object> out = service.importSnapshotXlsx(
                    resolveMc(mc, request), bytes, file.getOriginalFilename());
            int newRows = out.get("newRows") instanceof Number
                    ? ((Number) out.get("newRows")).intValue() : 0;
            int cells = out.get("changedCells") instanceof Number
                    ? ((Number) out.get("changedCells")).intValue() : 0;
            String msg = "已提交 " + cells + " 格" + (newRows > 0 ? "，新增 " + newRows + " 行到料计划" : "");
            return Result.success(msg, out);
        } finally {
            if (tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    /** 保存单元格（写回飞书）。 */
    @PostMapping("/save")
    public Result<Map<String, Object>> save(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) throws Exception {
        mc = resolveMc(mc, request);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edits = (List<Map<String, Object>>) body.get("edits");
        int n = service.saveCells(mc, edits);
        return Result.success("已保存 " + n + " 格", Map.of("written", n));
    }

    /** 新增行（同步插入飞书）。 */
    @PostMapping("/insert-rows")
    public Result<Map<String, Object>> insertRows(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) throws Exception {
        mc = resolveMc(mc, request);
        int beforeRowNo = body.get("beforeRowNo") == null ? 0
                : Integer.parseInt(String.valueOf(body.get("beforeRowNo")));
        int count = body.get("count") == null ? 1
                : Integer.parseInt(String.valueOf(body.get("count")));
        Integer seedRowNo = null;
        if (body.get("seedRowNo") != null) {
            seedRowNo = Integer.parseInt(String.valueOf(body.get("seedRowNo")));
        }
        Map<String, Object> info = service.insertRows(mc, beforeRowNo, count, seedRowNo);
        int n = info.get("inserted") instanceof Number
                ? ((Number) info.get("inserted")).intValue()
                : count;
        return Result.success("已插入 " + n + " 行", info);
    }

    private static String resolveMc(String mc, HttpServletRequest request) {
        Object attr = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        if (attr != null && StringUtils.hasText(String.valueOf(attr))) {
            return String.valueOf(attr).trim();
        }
        if (StringUtils.hasText(mc)) {
            return mc.trim();
        }
        return "";
    }
}