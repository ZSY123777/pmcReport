package com.pva.controller;

import com.pva.common.Result;
import com.pva.materialplan.MpBomExcelImportService;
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
import org.springframework.web.multipart.MultipartFile;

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

    private final MpBomExcelImportService bomImportService;

    public MpMaintainController(MpMaintainService service,
                                com.pva.service.PvaViewAllService viewAllService,
                                MpDemandFullExportService fullExportService,
                                MpBomExcelImportService bomImportService) {
        this.service = service;
        this.viewAllService = viewAllService;
        this.fullExportService = fullExportService;
        this.bomImportService = bomImportService;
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
                service.saveBom(mc, rows instanceof List ? (List<Map<String, Object>>) rows : null,
                        viewAllService));
    }

    /**
     * 两张表一起提交：先校验并保存 BOM，再保存光学投产汇总。
     * <p>BOM 机种必须在光学投产汇总中存在，所以同一请求里新增的机种也能被 BOM 使用：
     * 这里先落光学投产，再落 BOM。</p>
     */
    @PostMapping("/all/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveAll(@RequestParam(value = "mc", required = false) String mc,
                                               @RequestBody Map<String, Object> body) {
        Object demandRows = body == null ? null : body.get("demandRows");
        Object demandPeriods = body == null ? null : body.get("periods");
        Object bomRows = body == null ? null : body.get("bomRows");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (demandRows instanceof List) {
            out.put("demand", service.saveDemand(mc,
                    (List<Map<String, Object>>) demandRows,
                    demandPeriods instanceof List ? (List<Map<String, Object>>) demandPeriods : null,
                    viewAllService));
        }
        if (bomRows instanceof List) {
            out.put("bom", service.saveBom(mc, (List<Map<String, Object>>) bomRows, viewAllService));
        }
        Object demand = out.get("demand");
        Object bom = out.get("bom");
        if (demand instanceof Map) {
            out.put("versionNo", ((Map<String, Object>) demand).get("versionNo"));
        } else if (bom instanceof Map) {
            out.put("versionNo", ((Map<String, Object>) bom).get("versionNo"));
        }
        return Result.success("已提交", out);
    }

    /**
     * BOM维护 · Excel 导入（支持整包 RD「BOM清单&amp;需求-DP」一万多行）。
     *
     * @param preview {@code true} 只返回解析统计，不入库（用于确认弹窗）
     */
    @PostMapping("/bom/import-excel")
    public Result<Map<String, Object>> importBomExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "preview", defaultValue = "false") boolean preview) {
        return Result.success(preview ? "解析完成" : "已导入并提交",
                bomImportService.importExcel(file, mc, preview, viewAllService));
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