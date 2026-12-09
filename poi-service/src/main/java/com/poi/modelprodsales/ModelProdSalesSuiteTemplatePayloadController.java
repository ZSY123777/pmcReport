package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport;
import com.poi.schema.SysBizAuditService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.OutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「宏生成模板」尝试：本机宏把项目信息文件 POST 上来，后端按填写副本同一套计算
 * 产出 payload 工作簿（_格/_号/_宽/_样式/_参数 五张数据表），宏再整片填进模板表。
 * 只读配置，不写库。本机回环或已登录可调用。
 */
@Slf4j
@RestController
@RequestMapping("/model-prod-sales/suite-template")
public class ModelProdSalesSuiteTemplatePayloadController {

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;

    @PostMapping("/payload")
    public void payload(@RequestParam("period") String period,
                        HttpServletRequest request,
                        HttpServletResponse response) {
        String actor = username(request);
        if (!StringUtils.hasText(actor) && !loopback(request)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "请先登录");
            return;
        }
        try {
            YearMonth ym = YearMonth.parse(period == null ? "" : period.trim());
            byte[] sourceBytes = readAll(request.getInputStream());
            if (sourceBytes.length < 4) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "请求体里没有文件内容");
                return;
            }
            List<Map<String, String>> masters = extractMasters(sourceBytes);
            if (masters.isEmpty()) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "项目信息里没有读到任何一套");
                return;
            }
            byte[] payload = ModelProdSalesFillMacroTemplateSupport.writePayload(ym, masters, null);
            auditOk(request, "suite_template_payload", "period", period,
                    "宏生成模板·payload " + period + " 套数=" + masters.size(), null);
            writeDownload(response, payload);
        } catch (java.time.format.DateTimeParseException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "period 格式应为 yyyy-MM");
        } catch (IllegalArgumentException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.error("宏生成模板·payload 失败 period={}", period, e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "生成失败：" + e.getMessage());
        }
    }

    /** 项目信息文件 → 套数据（与项目信息区上传保存用同一个解析器）。 */
    static List<Map<String, String>> extractMasters(byte[] fileBytes) throws Exception {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(fileBytes, "读取项目信息")) {
            List<ModelProdSalesUserSuiteSheetSupport.Suite> suites =
                    ModelProdSalesUserSuiteSheetSupport.extract(wb);
            List<Map<String, String>> masters = new ArrayList<Map<String, String>>();
            for (ModelProdSalesUserSuiteSheetSupport.Suite suite : suites) {
                if (suite != null && suite.fields != null && !suite.fields.isEmpty()) {
                    masters.add(new LinkedHashMap<String, String>(suite.fields));
                }
            }
            return masters;
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
    }

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute("fileVaultUsername");
        return u == null ? "" : String.valueOf(u);
    }

    /** 本机回环放行（宏在本机直连 127.0.0.1:8081）。 */
    private static boolean loopback(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String addr = request.getRemoteAddr();
        return "127.0.0.1".equals(addr) || "0:0:0:0:0:0:0:1".equals(addr) || "::1".equals(addr);
    }

    private void auditOk(HttpServletRequest request, String action, String targetType, String targetId,
                         String summary, Object detail) {
        if (bizAuditService == null) return;
        try {
            bizAuditService.ok(SysBizAuditService.MOD_MODEL_PROD_SALES, action, username(request),
                    targetType, targetId, summary, detail);
        } catch (Exception ignore) {
            /* never break business */
        }
    }

    private static void writeDownload(HttpServletResponse response, byte[] data) throws Exception {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setContentLength(data.length);
        response.setHeader("Content-Disposition", "attachment; filename=\"suite-template-payload.xlsx\"");
        OutputStream out = response.getOutputStream();
        out.write(data);
        out.flush();
    }

    private static byte[] readAll(java.io.InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                bos.write(buf, 0, n);
            }
        }
        return bos.toByteArray();
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        if (response.isCommitted()) {
            return;
        }
        try {
            response.resetBuffer();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "生成失败" : message.replace("\"", "'");
            response.getWriter().write("{\"error\":\"" + safe + "\"}");
            response.getWriter().flush();
        } catch (Exception ignored) {
            // ignore
        }
    }
}
