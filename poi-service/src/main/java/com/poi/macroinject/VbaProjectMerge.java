package com.poi.macroinject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 把新宏工程叠进已有工程：不同名模块留下，同名模块整份替换；
 * 其他模块里若有同名的公开宏，删掉旧过程，避免 Excel 报名称冲突。
 */
final class VbaProjectMerge {

    private VbaProjectMerge() {
    }

    static byte[] merge(byte[] hostBin, byte[] incomingBin) {
        VbaProject host = VbaProject.read(hostBin);
        VbaProject incoming = VbaProject.read(incomingBin);
        List<String> incomingModules = new ArrayList<String>();
        Set<String> incomingProcs = new LinkedHashSet<String>();
        for (VbaProject.Module module : incoming.modules) {
            if (module.document) {
                continue;
            }
            incomingModules.add(module.name);
            incomingProcs.addAll(incoming.publicProcNames(module));
            if (host.find(module.name) != null) {
                host.replaceModule(module);
            } else {
                host.addModule(module);
            }
        }
        List<String> procNames = new ArrayList<String>(incomingProcs);
        for (VbaProject.Module module : host.modules) {
            if (containsIgnoreCase(incomingModules, module.name)) {
                continue;
            }
            host.stripPublicProcs(module, procNames);
        }
        return host.write();
    }

    private static boolean containsIgnoreCase(List<String> names, String value) {
        for (String name : names) {
            if (name != null && name.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
