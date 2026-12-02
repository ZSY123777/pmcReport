package com.pva.bottleneck;

import com.pva.feishu.FeishuSheetClient;
import com.pva.service.ArrivalPlanSheetService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/** 手工验证：飞书到料计划读取（需要外网 + 飞书权限，默认跳过）。 */
class ArrivalPlanSheetProbeTest {

    @Test
    void probe() throws Exception {
        String appId = System.getenv("APS_APP_ID");
        String secret = System.getenv("APS_SECRET");
        if (appId == null || secret == null) {
            return;
        }
        FeishuSheetClient client = new FeishuSheetClient(appId, secret);
        ArrivalPlanSheetService svc = new ArrivalPlanSheetService(client);
        Map<String, Object> out = svc.sheet("孙静");
        List<?> headers = (List<?>) out.get("headers");
        List<?> rows = (List<?>) out.get("rows");
        List<?> merges = (List<?>) out.get("merges");
        System.out.println("headers=" + (headers == null ? 0 : headers.size()));
        System.out.println("rows=" + (rows == null ? 0 : rows.size()));
        System.out.println("merges=" + (merges == null ? 0 : merges.size()));
        System.out.println("myView=" + out.get("myView"));
        System.out.println("frozen=" + out.get("frozenRowCount") + "/" + out.get("frozenColCount"));
    }
}