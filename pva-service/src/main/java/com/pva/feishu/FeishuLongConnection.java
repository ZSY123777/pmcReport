package com.pva.feishu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.service.im.ImService;
import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.lark.oapi.ws.Client;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 飞书长连接客户端。本地测试时选择「使用长连接接收回调」即可。
 */
@Component
public class FeishuLongConnection {

    private static final Logger log = LoggerFactory.getLogger(FeishuLongConnection.class);

    @Value("${feishu.app-id:}")
    private String appId;

    @Value("${feishu.app-secret:}")
    private String appSecret;

    private final ObjectMapper objectMapper;
    private final FeishuWorkOrderService workOrderService;

    public FeishuLongConnection(ObjectMapper objectMapper,
                                FeishuWorkOrderService workOrderService) {
        this.objectMapper = objectMapper;
        this.workOrderService = workOrderService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (appId == null || appId.trim().isEmpty()
                || appSecret == null || appSecret.trim().isEmpty()) {
            log.warn("飞书 App ID / App Secret 未配置，跳过长连接启动");
            return;
        }
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    EventDispatcher dispatcher = EventDispatcher.newBuilder("", "")
                            .onP2MessageReceiveV1(new ImService.P2MessageReceiveV1Handler() {
                                @Override
                                public void handle(P2MessageReceiveV1 event) throws Exception {
                                    String json = com.lark.oapi.core.utils.Jsons.DEFAULT
                                            .toJson(event.getEvent());
                                    workOrderService.saveFromEvent(objectMapper.readTree(json));
                                }
                            })
                            .build();
                    log.info("正在连接飞书长连接...");
                    new Client.Builder(appId.trim(), appSecret.trim())
                            .eventHandler(dispatcher)
                            .build()
                            .start();
                } catch (Exception e) {
                    log.error("飞书长连接启动失败", e);
                }
            }
        }, "feishu-long-connection");
        thread.setDaemon(true);
        thread.start();
    }
}
