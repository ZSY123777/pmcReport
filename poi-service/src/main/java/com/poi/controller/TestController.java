package com.poi.controller;

import com.poi.common.Result;
import com.poi.schema.SysPortKeepaliveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 测试控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/test")
public class TestController {
    
    @Autowired
    private SysPortKeepaliveService portKeepaliveService;

    /**
     * 健康检查接口
     */
    @GetMapping("/health")
    public Result<String> health() {
        return Result.success("服务运行正常");
    }

    /**
     * 本机端口是否在听。给另一台机器的巡检调用：办公网防火墙挡住 8081/18081 时，
     * 由正式机自己连 127.0.0.1，结果再被本地系统记录中心收下。
     */
    @GetMapping("/listen-ports")
    public Result<Map<String, Object>> listenPorts() {
        return Result.success(portKeepaliveService.loopbackReport());
    }
    
    /**
     * 获取服务信息
     */
    @GetMapping("/info")
    public Result<Map<String, Object>> info() {
        Map<String, Object> info = new HashMap<>();
        info.put("serviceName", "POI Service");
        info.put("version", "1.0.0");
        info.put("description", "轻量级POI处理服务");
        return Result.success(info);
    }
}

