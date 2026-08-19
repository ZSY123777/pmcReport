package com.poi.splitmonth;

import java.util.Map;

public interface SplitMonthService {

    String FILE_CATEGORY = "split_month_week";
    /** 瓶颈页历史遗留分类，列表/清空时一并处理 */
    String FILE_CATEGORY_LEGACY = "bottleneck_split_month_week";

    Map<String, Object> splitFirstMonthToWeekAndSave(byte[] input, String origFileName,
                                                      java.util.List<String> selectedSheets) throws Exception;

    Map<String, Object> inspectFirstMonth(byte[] input) throws Exception;

    Map<String, Object> clearHistory();
}
