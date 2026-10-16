package com.poi.schedule;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 兼容入口：列表逻辑已迁至 {@link ScheduledTaskAdminService}。
 */
@Service
public class ScheduledTaskCatalogService {

    @Autowired
    private ScheduledTaskAdminService adminService;

    public Map<String, Object> list() {
        return adminService.list();
    }
}
