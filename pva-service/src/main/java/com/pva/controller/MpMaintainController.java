package com.pva.controller;

import com.pva.common.Result;
import com.pva.materialplan.MpDemandFullExportService;
import com.pva.materialplan.MpMaintainService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物料计划 · 缺料管理：BOM维护表 / 机种需求维护表（在线 Excel 编辑）。
 * 与其它 PVA 页一致用 {@code mc} 参数传当前登录人。
 */
@RestController
@RequestMapping("/mp-maintain")
public class MpMaintainController {

    private final MpMaintainService service;

    private final com.pva.service.PvaViewAllService viewAllService;

    private final MpDemandFullExportService fullExportService;

    public MpMaintainController(MpMaintainService service,
                                com.pva.service.PvaViewAllService viewAllService,
                                MpDemandFullExportService fullExportService) {
        this.service = service;
        this.viewAllService = viewAllService;
        this.fullExportService = fullExportService;
    }

    /** 本次动态周区间（按服务器执行时间生成），前端可用于预览。 */
    @GetMapping("/periods")
    public Result<List<Map<String, Object>>> periods() {
        return Result.success(MpMaintainService.currentPeriods());
    }

    /** 本周自动版本号（年月WK），前端展示与提交提示用。 */
    @GetMapping("/version")
    public Result<Map<String, Object>> version() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", MpMaintainService.currentVersionNo());
        return Result.success(out);
    }

    @GetMapping("/bom")
    public Result<Map<String, Object>> loadBom(@RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.loadBom(mc));
    }

    @PostMapping("/bom/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveBom(@RequestParam(value = "mc", required = false) String mc,
                                               @RequestBody Map<String, Object> body) {
        Object rows = body == null ? null : body.get("rows");
        return Result.success("已提交",
                service.saveBom(mc, rows instanceof List ? (List<Map<String, Object>>) rows : null));
    }

    /**
     * 光学投产汇总。
     *
     * @param scope self=只看本人（默认，可提交）；all=看全部（只读，含版本号）
     */
    @GetMapping("/demand")
    public Result<Map<String, Object>> loadDemand(@RequestParam(value = "mc", required = false) String mc,
                                                  @RequestParam(value = "scope", required = false) String scope) {
        return Result.success(service.loadDemand(mc, scope, viewAllService));
    }

    /** 可筛选的 MC 列表（所有人），供「筛选别人的料号」下拉用。 */
    @GetMapping("/demand/mc-list")
    public Result<List<String>> mcList() {
        return Result.success(service.listMc());
    }

    @PostMapping("/demand/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveDemand(@RequestParam(value = "mc", required = false) String mc,
                                                  @RequestBody Map<String, Object> body) {
        Object rows = body == null ? null : body.get("rows");
        Object periods = body == null ? null : body.get("periods");
        return Result.success("已提交", service.saveDemand(mc,
                rows instanceof List ? (List<Map<String, Object>>) rows : null,
                periods instanceof List ? (List<Map<String, Object>>) periods : null,
                viewAllService));
    }

    /**
     * 整包导出：一个 xlsx 内按参考文件顺序铺多张 Sheet
     * （光学投产汇总 / PCBA投产汇总 / 库存 / PIC需求 / 透视数据-DP1·DP2 /
     * BOM清单&amp;需求-DP / 大替代组 / 大制程），跳过 Sheet1/2/3。
     *
     * @param scope self=本人（默认）| all=全部
     */
    @GetMapping("/demand/export-full")
    public ResponseEntity<byte[]> exportFull(@RequestParam(value = "mc", required = false) String mc,
                                            @RequestParam(value = "scope", required = false) String scope) {
        try {
            byte[] bytes = fullExportService.exportFull(mc, scope);
            String fileName = "光学投产汇总_整包_" + MpMaintainService.currentVersionNo()
                    + "_" + java.time.LocalDate.now() + ".xlsx";
            String encoded = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"demand-full.xlsx\"; filename*=UTF-8''" + encoded)
                    .contentType(MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(bytes);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("整包导出失败：" + ex.getMessage(), ex);
        }
    }
}