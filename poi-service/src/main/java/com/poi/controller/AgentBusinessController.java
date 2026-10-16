package com.poi.controller;

import com.poi.agent.AgentBusinessService;
import com.poi.common.Result;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 测试 Agent 页面业务目录（数据库）。页面据此展示业务清单并下发。
 */
@Slf4j
@RestController
@RequestMapping("/agent/businesses")
public class AgentBusinessController {

    @Autowired
    private AgentBusinessService businessService;

    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        try {
            return Result.success("查询成功", businessService.listEnabled());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载 Agent 业务目录失败", log);
        }
    }
}