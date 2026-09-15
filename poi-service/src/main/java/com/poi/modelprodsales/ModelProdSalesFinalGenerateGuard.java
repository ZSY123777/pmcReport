package com.poi.modelprodsales;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 历史「生成产销表」占用查询接口。内存已足够并行，不再互斥；snapshot 恒为未占用。
 */
public final class ModelProdSalesFinalGenerateGuard {

    private ModelProdSalesFinalGenerateGuard() {
    }

    /**
     * 进入区已无锁，仅保留 try-with-resources 形态以免改调用方。
     */
    public static AutoCloseable tryEnter(String username) {
        return () -> {
        };
    }

    /** 供前端轮询：已取消互斥，始终返回未占用。 */
    public static Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("busy", false);
        out.put("holder_username", null);
        out.put("started_at_epoch_ms", null);
        out.put("elapsed_sec", null);
        out.put("message", "当前不限制并行生成产销表");
        return out;
    }

    static boolean isHeld() {
        return false;
    }

    static String holder() {
        return null;
    }
}
