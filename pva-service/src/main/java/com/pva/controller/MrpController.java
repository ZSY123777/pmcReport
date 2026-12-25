package com.pva.controller;

import com.pva.common.Result;
import com.pva.excel.PvaExcelBytes;
import com.pva.mrp.MrpBaseDataIngestService;
import com.pva.mrp.MrpEngineRunner;
import com.pva.mrp.MrpProductionPlanIngestService;
import com.pva.mrp.MrpQueryService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 研发场景 MRP：运算触发（Python 引擎）+ 按批次只读查询。
 */
@RestController
@RequestMapping("/mrp")
public class MrpController {

    private final MrpEngineRunner engine;
    private final MrpQueryService query;
    private final MrpProductionPlanIngestService planIngest;
    private final MrpBaseDataIngestService baseIngest;

    public MrpController(MrpEngineRunner engine, MrpQueryService query,
            MrpProductionPlanIngestService planIngest, MrpBaseDataIngestService baseIngest) {
        this.engine = engine;
        this.query = query;
        this.planIngest = planIngest;
        this.baseIngest = baseIngest;
    }

    /** 单个输入表的行数（导入后刷新统计用，不统计其它表）。 */
    @GetMapping("/input/count")
    public Result<Map<String, Object>> inputCount(@RequestParam("view") String view) {
        return Result.success(query.inputCount(view));
    }

    @GetMapping("/meta")
    public Result<Map<String, Object>> meta() {
        return Result.success(query.meta());
    }

    @GetMapping("/selfcheck")
    public Result<Map<String, Object>> selfcheck() {
        return wrapEngine(engine.selfcheck());
    }

    @PostMapping("/schema/init")
    public Result<Map<String, Object>> initSchema() {
        return wrapEngine(engine.initSchema());
    }

    /**
     * 机种产销「项目」工作簿 → mrp_production_plan 原始长表（PVA 内解析，与 poi 口径一致）。
     * 前端在 poi 个人上传成功后，用同一份 xlsx + fileId 调此接口即可。
     */
    @PostMapping("/plan/ingest-mps")
    public Result<Map<String, Object>> ingestMpsPlan(
            @RequestParam("file") MultipartFile file,
            @RequestParam("fileId") int fileId,
            @RequestParam(value = "period", required = false) String periodKey,
            @RequestParam(value = "mc", required = false) String operator) {
        if (file == null || file.isEmpty()) {
            return Result.error("请上传产销工作簿");
        }
        if (fileId <= 0) {
            return Result.error("fileId 无效");
        }
        try {
            PvaExcelBytes.requireExcelFileName(file.getOriginalFilename());
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "mps.xlsx";
            String actor = StringUtils.hasText(operator) ? operator.trim() : "";
            int rows = planIngest.ingestMpsProjectSheet(
                    file.getBytes(), fileId, periodKey, name, actor);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("fileId", fileId);
            data.put("rows", rows);
            data.put("sourceKind", MrpProductionPlanIngestService.SOURCE_KIND_MPS);
            return Result.success("已写入 mrp_production_plan", data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("落库失败：" + e.getMessage());
        }
    }

    /** 基础数据导入：库存与在途（stock_opo）/ 制程参数（routing）。 */
    @PostMapping("/input/ingest")
    public Result<Map<String, Object>> ingestBaseData(
            @RequestParam("file") MultipartFile file,
            @RequestParam("view") String view,
            @RequestParam(value = "mc", required = false) String operator) {
        if (file == null || file.isEmpty()) {
            return Result.error("请上传工作簿");
        }
        if (!"stock_opo".equals(view) && !"routing".equals(view)) {
            return Result.error("不支持的导入类型：" + view);
        }
        try {
            PvaExcelBytes.requireExcelFileName(file.getOriginalFilename());
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename() : "mrp.xlsx";
            String actor = StringUtils.hasText(operator) ? operator.trim() : "";
            int rows = baseIngest.ingest(view, file.getBytes(), name, actor);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("view", view);
            data.put("rows", rows);
            return Result.success("已写入 " + MrpBaseDataIngestService.tableOf(view), data);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("落库失败：" + e.getMessage());
        }
    }

    /** 手动触发一次 MRP 运算（同步，可能长达数分钟）。 */
    @PostMapping("/run")
    public Result<Map<String, Object>> run(
            @RequestBody Map<String, Object> body,
            @RequestParam(value = "mc", required = false) String mc) {
        Map<String, Object> payload = body != null ? new LinkedHashMap<>(body) : new LinkedHashMap<>();
        if (StringUtils.hasText(mc) && !payload.containsKey("operator")) {
            payload.put("operator", mc.trim());
        }
        return wrapEngine(engine.run(payload));
    }

    @GetMapping("/runs")
    public Result<Map<String, Object>> runs(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        return Result.success(query.listRuns(page, pageSize));
    }

    @GetMapping("/plan/sheet-grid")
    public Result<Map<String, Object>> planSheetGrid(
            @RequestParam(value = "fileId", required = false) Integer fileId,
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "metric", required = false) String metric,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "80") int pageSize) {
        try {
            return Result.success(query.planSheetGrid(fileId, projectCode, metric, page, pageSize));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    /** 制程参数宽表：一行 = 项目组 × 制程，周次横向展开（与计划输入一致）。 */
    @GetMapping("/routing/sheet-grid")
    public Result<Map<String, Object>> routingSheetGrid(
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "50") int pageSize) {
        return Result.success(query.routingSheetGrid(projectCode, page, pageSize));
    }

    @GetMapping("/input/query")
    public Result<Map<String, Object>> queryInput(
            @RequestParam("view") String view,
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "metric", required = false) String metric,
            @RequestParam(value = "fileId", required = false) Integer fileId,
            @RequestParam(value = "sourceKind", required = false) String sourceKind,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "50") int pageSize) {
        try {
            return Result.success(query.queryInput(view, materialNo, projectCode, metric, fileId,
                    sourceKind, page, pageSize));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/grid")
    public Result<Map<String, Object>> grid(
            @RequestParam("runNo") String runNo,
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "materialName", required = false) String materialName,
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "madeType", required = false) String madeType,
            @RequestParam(value = "plant", required = false) String plant,
            @RequestParam(value = "weekFrom", required = false) String weekFrom,
            @RequestParam(value = "weekTo", required = false) String weekTo,
            @RequestParam(value = "gapOnly", defaultValue = "false") boolean gapOnly,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "50") int pageSize) {
        try {
            return Result.success(query.planningGrid(
                    runNo, materialNo, materialName, projectCode, madeType, plant,
                    weekFrom, weekTo, gapOnly, page, pageSize));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/demand/projects")
    public Result<Map<String, Object>> demandProjects(
            @RequestParam("runNo") String runNo,
            @RequestParam(value = "materialNo", required = false) String materialNo) {
        try {
            return Result.success(query.demandProjects(runNo, materialNo));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    /** 需求明细树：只取粗需求（成品 + 制程），BOM 细需求单独走聚合接口。 */
    @GetMapping("/demand/rough")
    public Result<Map<String, Object>> demandRough(
            @RequestParam("runNo") String runNo,
            @RequestParam("projectCode") String projectCode) {
        try {
            return Result.success(query.demandRough(runNo, projectCode));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    /** BOM 细需求：按 客户 × 制程阶段 × 料号 聚合，默认只返回数量最大的前 N 个料号。 */
    @GetMapping("/demand/bom")
    public Result<Map<String, Object>> demandBom(
            @RequestParam("runNo") String runNo,
            @RequestParam("projectCode") String projectCode,
            @RequestParam(value = "machineModel", required = false) String machineModel,
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "processStage", required = false) String processStage,
            @RequestParam(value = "limit", defaultValue = "300") int limit) {
        try {
            return Result.success(
                    query.demandBom(runNo, projectCode, machineModel, materialNo, processStage, limit));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/query")
    public Result<Map<String, Object>> query(
            @RequestParam("view") String view,
            @RequestParam("runNo") String runNo,
            @RequestParam(value = "materialNo", required = false) String materialNo,
            @RequestParam(value = "projectCode", required = false) String projectCode,
            @RequestParam(value = "gapOnly", defaultValue = "false") boolean gapOnly,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "50") int pageSize) {
        try {
            return Result.success(query.query(
                    view, runNo, materialNo, projectCode, gapOnly, page, pageSize));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    private Result<Map<String, Object>> wrapEngine(Map<String, Object> out) {
        if (out == null || out.isEmpty()) {
            return Result.error("MRP 引擎无响应");
        }
        Object ok = out.get("ok");
        if (Boolean.FALSE.equals(ok)) {
            String msg = out.get("error") != null ? String.valueOf(out.get("error")) : "MRP 引擎执行失败";
            return Result.error(msg);
        }
        return Result.success(out);
    }
}