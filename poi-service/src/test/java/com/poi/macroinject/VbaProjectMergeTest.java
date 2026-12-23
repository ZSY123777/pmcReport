package com.poi.macroinject;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VbaProjectMergeTest {

    @Test
    void mergeKeepsHostModuleAndAddsIncoming() throws Exception {
        byte[] host = readResource("/modelprodsales/vbaProject-refresh.bin");
        byte[] incoming = readResource("/macroinject/value-export/vbaProject.bin");
        VbaProject merged = VbaProject.read(VbaProjectMerge.merge(host, incoming));
        assertTrue(merged.moduleNames().contains("MpsRefresh"));
        assertTrue(merged.moduleNames().contains("MpsMacroValueExport"));
        assertTrue(merged.sourceOf(merged.find("MpsRefresh")).contains("MpsRunGenerateProd"));
        assertTrue(merged.sourceOf(merged.find("MpsMacroValueExport")).contains("导出数值版"));
    }

    @Test
    void sameModuleNameIsReplaced() throws Exception {
        byte[] incoming = readResource("/macroinject/value-export/vbaProject.bin");
        byte[] once = VbaProjectMerge.merge(incoming, incoming);
        VbaProject project = VbaProject.read(once);
        int count = 0;
        for (String name : project.moduleNames()) {
            if ("MpsMacroValueExport".equals(name)) {
                count++;
            }
        }
        assertEquals(1, count);
        assertTrue(project.sourceOf(project.find("MpsMacroValueExport")).contains("批量导出数值版"));
    }

    @Test
    void samePublicMacroNameInOtherModuleIsRemoved() throws Exception {
        byte[] incoming = readResource("/macroinject/value-export/vbaProject.bin");
        VbaProject host = VbaProject.read(incoming);
        VbaProject.Module original = host.find("MpsMacroValueExport");
        VbaProject.Module copy = new VbaProject.Module();
        copy.name = "OldExport";
        copy.streamName = "OldExport";
        copy.offset = original.offset;
        copy.document = false;
        copy.ownerCodePage = original.ownerCodePage;
        copy.streamBytes = original.streamBytes;
        copy.dirRecord = original.dirRecord.clone();
        host.addModule(copy);
        byte[] hostBin = host.write();

        VbaProject merged = VbaProject.read(VbaProjectMerge.merge(hostBin, incoming));
        assertTrue(merged.moduleNames().contains("OldExport"));
        assertTrue(merged.moduleNames().contains("MpsMacroValueExport"));
        String leftover = merged.sourceOf(merged.find("OldExport"));
        assertFalse(leftover.contains("Sub 导出数值版"));
        assertFalse(leftover.contains("Sub 批量导出数值版"));
        assertTrue(merged.sourceOf(merged.find("MpsMacroValueExport")).contains("Sub 导出数值版"));
        List<String> names = merged.publicProcNames(merged.find("MpsMacroValueExport"));
        assertTrue(names.contains("导出数值版"));
    }

    @Test
    void stripPublicProcsLeavesPrivateHelpers() {
        String source = "Attribute VB_Name = \"Demo\"\r\n"
                + "Public Sub KeepMe()\r\nEnd Sub\r\n"
                + "Public Sub 导出数值版()\r\nEnd Sub\r\n"
                + "Private Sub Hidden()\r\nEnd Sub\r\n";
        String out = VbaProject.stripPublicProcs(source, Arrays.asList("导出数值版"));
        assertTrue(out.contains("Sub KeepMe"));
        assertFalse(out.contains("Sub 导出数值版"));
        assertTrue(out.contains("Sub Hidden"));
    }

    private static byte[] readResource(String path) throws Exception {
        try (InputStream in = VbaProjectMergeTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing " + path);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    bos.write(buf, 0, n);
                }
            }
            return bos.toByteArray();
        }
    }
}
