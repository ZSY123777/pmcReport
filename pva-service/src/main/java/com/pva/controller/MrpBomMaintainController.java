package com.pva.controller;

import com.pva.common.Result;
import com.pva.mrp.MrpBomExcelImportService;
import com.pva.mrp.MrpBomService;
import com.pva.service.PvaViewAllService;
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
 * MRP 基础参数 · BOM维护（在线表格编辑 + Excel 导入）。
 * <p>底层 {@link MrpBomService}；物料计划仍可通过 {@link MpMaintainController} 的 {@code /mp-maintain/bom} 访问同表。</p>
 */
@RestController
@RequestMapping("/mrp/bom")
public class MrpBomMaintainController {

    private final MrpBomService bomService;
    private final PvaViewAllService viewAllService;
    private final MrpBomExcelImportService bomImportService;

    public MrpBomMaintainController(MrpBomService bomService,
            PvaViewAllService viewAllService,
            MrpBomExcelImportService bomImportService) {
        this.bomService = bomService;
        this.viewAllService = viewAllService;
        this.bomImportService = bomImportService;
    }

    /** 本周版本号（年月WK）。 */
    @GetMapping("/version")
    public Result<Map<String, Object>> version() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", MrpBomService.currentVersionNo());
        return Result.success(out);
    }

    /**
     * BOM 行。
     *
     * @param scope {@code self} 我的 BOM（默认）；{@code all} 全部 BOM（只读）
     */
    @GetMapping("/rows")
    public Result<Map<String, Object>> rows(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "scope", defaultValue = "self") String scope) {
        return Result.success(bomService.loadBom(mc, scope, viewAllService));
    }

    /** 提交：按机种覆盖本人旧 BOM 行。 */
    @PostMapping("/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> save(@RequestParam(value = "mc", required = false) String mc,
            @RequestBody Map<String, Object> body) {
        Object rows = body == null ? null : body.get("rows");
        return Result.success("已提交",
                bomService.saveBom(mc, rows instanceof List ? (List<Map<String, Object>>) rows : null,
                        viewAllService));
    }

    /** Excel 导入；preview=true 只解析不入库。 */
    @PostMapping("/import-excel")
    public Result<Map<String, Object>> importExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "preview", defaultValue = "false") boolean preview) {
        return Result.success(preview ? "解析完成" : "已导入并提交",
                bomImportService.importExcel(file, mc, preview, viewAllService));
    }
}
