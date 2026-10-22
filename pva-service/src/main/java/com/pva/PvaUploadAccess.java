package com.pva;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class PvaUploadAccess {

    private static final List<String> ALLOW = Arrays.asList("赵永晓", "王月娟", "admin");

    private PvaUploadAccess() {
    }

    public static boolean canUpload(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String allow : ALLOW) {
            if (allow.equalsIgnoreCase(name) || allow.toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        return false;
    }

    public static void require(String viewer) {
        if (!canUpload(viewer)) {
            throw new IllegalArgumentException("原始表上传仅对赵永晓、王月娟、admin 开放");
        }
    }
}
