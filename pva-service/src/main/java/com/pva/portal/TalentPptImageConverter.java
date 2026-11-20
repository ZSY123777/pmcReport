package com.pva.portal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 把上传的 .pptx 转成逐页 PNG，供前端按图片翻页预览。
 *
 * 为什么要转图片：
 * 前端 @vue-office/pptx 在部分环境下能挂载但渲染不出幻灯片（DOM 为空、无报错），
 * 换成图片后不依赖浏览器端解析 PPT，兼容性和稳定性都更好。
 *
 * 转换方式（按可用性自动选择，都走外部命令，不引入 Java 依赖）：
 * 1) LibreOffice：pptx → pdf → pdftoppm 拆页（Linux 生产环境推荐）
 * 2) Windows 有 Office：用 PowerPoint COM 直接导出 PNG（本地开发可用）
 *
 * 结果缓存在数据目录下，同一份 PPT 只转一次。
 */
@Slf4j
@Service
public class TalentPptImageConverter {

    /** 转换结果目录名（每个 PPT 一个子目录：<id>/slide-1.png ...） */
    private static final String SLIDE_DIR = "slides";

    @Value("${pva.talent-ppt.directory:./data/talent-ppt}")
    private String directory;

    /** 转图开关：关掉后前端退回「只能下载」 */
    @Value("${pva.talent-ppt.render-images:true}")
    private boolean renderImages;

    /** 单页最大宽度像素（过大只是浪费内存，预览用足够） */
    @Value("${pva.talent-ppt.image-width:1600}")
    private int imageWidth;

    /** 转换超时（秒）：大文件解析较慢 */
    @Value("${pva.talent-ppt.convert-timeout-seconds:180}")
    private int timeoutSeconds;

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    public boolean isEnabled() {
        return renderImages;
    }

    /** 该 PPT 是否已经转好图片 */
    public boolean hasSlides(String id) {
        return !listSlideFiles(id).isEmpty();
    }

    /** 读取第 index 页（从 0 开始）的 PNG 字节；不存在返回 null */
    public byte[] readSlide(String id, int index) throws IOException {
        List<Path> files = listSlideFiles(id);
        if (index < 0 || index >= files.size()) {
            return null;
        }
        return Files.readAllBytes(files.get(index));
    }

    /** 页数 */
    public int slideCount(String id) {
        return listSlideFiles(id).size();
    }

    /**
     * 确保 PPT 已转成图片（幂等）。返回页数；失败返回 0。
     * 已经有结果时直接返回，不重复转换。
     */
    public synchronized int ensureSlides(String id, File pptx) {
        if (!renderImages || pptx == null || !pptx.isFile()) {
            return 0;
        }
        int existing = slideCount(id);
        if (existing > 0) {
            return existing;
        }
        Path outDir = baseDir().resolve(SLIDE_DIR).resolve(id);
        try {
            Files.createDirectories(outDir);
        } catch (IOException e) {
            log.warn("人才盘点：创建图片目录失败 id={}: {}", id, e.getMessage());
            return 0;
        }
        boolean ok = convertWithLibreOffice(pptx, outDir) || convertWithPowerPoint(pptx, outDir);
        if (!ok) {
            log.warn("人才盘点：PPT 转图片失败（未找到可用的 LibreOffice / PowerPoint）id={}", id);
            return 0;
        }
        int count = slideCount(id);
        log.info("人才盘点：PPT 已转图片 id={} 页数={}", id, count);
        return count;
    }

    /** 已转好的页文件，文件名按数字排序 */
    private List<Path> listSlideFiles(String id) {
        Path dir = baseDir().resolve(SLIDE_DIR).resolve(id);
        if (!Files.isDirectory(dir)) {
            return new ArrayList<>();
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        return n.endsWith(".png") && n.startsWith("slide");
                    })
                    .sorted(Comparator.comparingInt(TalentPptImageConverter::slideIndex))
                    .collect(java.util.stream.Collectors.toList());
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** 从 slide-12.png 解析出 12，用于稳定排序 */
    private static int slideIndex(Path p) {
        String n = p.getFileName().toString();
        String digits = n.replaceAll("\\D+", "");
        try {
            return Integer.parseInt(digits);
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }

    // ── 方式一：LibreOffice（Linux / 装了 LO 的机器）─────────────

    private boolean convertWithLibreOffice(File pptx, Path outDir) {
        String soffice = findExecutable("soffice", "/usr/bin/soffice", "/usr/lib/libreoffice/program/soffice");
        if (soffice == null) {
            return false;
        }
        try {
            Path work = Files.createTempDirectory("pptx2pdf-");
            // 1) pptx → pdf
            List<String> cmd = Arrays.asList(soffice, "--headless", "--norestore",
                    "--convert-to", "pdf", "--outdir", work.toString(), pptx.getAbsolutePath());
            if (!run(cmd, work)) {
                return false;
            }
            File pdf = null;
            try (Stream<Path> s = Files.list(work)) {
                pdf = s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".pdf"))
                        .map(Path::toFile).findFirst().orElse(null);
            }
            if (pdf == null) {
                return false;
            }
            // 2) pdf → png 逐页
            String pdftoppm = findExecutable("pdftoppm", "/usr/bin/pdftoppm");
            if (pdftoppm != null) {
                List<String> split = Arrays.asList(pdftoppm, "-png", "-r", "110",
                        "-scale-to", String.valueOf(Math.max(800, imageWidth)),
                        pdf.getAbsolutePath(), outDir.resolve("slide").toString());
                run(split, outDir);
            }
            // 清理临时 pdf
            try {
                Files.deleteIfExists(pdf.toPath());
                Files.deleteIfExists(work);
            } catch (Exception ignore) {
                // ignore
            }
            return slideCountByDir(outDir) > 0;
        } catch (Exception e) {
            log.warn("人才盘点：LibreOffice 转图异常: {}", e.getMessage());
            return false;
        }
    }

    // ── 方式二：Windows PowerPoint COM ──────────────────────────

    private boolean convertWithPowerPoint(File pptx, Path outDir) {
        if (!isWindows()) {
            return false;
        }
        String ps = findExecutable("powershell", "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe");
        if (ps == null) {
            return false;
        }
        /*
         * 用 PowerPoint COM 导出每一页为 PNG。
         * SaveAs 的 ppSaveAsPNG=18 会导出到同名文件夹，再用 Export 逐页更可控。
         */
        String script =
                "$ErrorActionPreference='Stop';" +
                "$app=New-Object -ComObject PowerPoint.Application;" +
                "try{" +
                " $p=$app.Presentations.Open('" + escapePs(pptx.getAbsolutePath()) + "',$true,$false,$false);" +
                " $n=$p.Slides.Count;" +
                " for($i=1;$i -le $n;$i++){" +
                "  $p.Slides.Item($i).Export('" + escapePs(outDir.resolve("slide").toString()) + "'+$i+'.png','PNG'," + Math.max(800, imageWidth) + ");" +
                " }" +
                " $p.Close();" +
                "}finally{$app.Quit()}" ;
        try {
            List<String> cmd = Arrays.asList(ps, "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-Command", script);
            return run(cmd, outDir) && slideCountByDir(outDir) > 0;
        } catch (Exception e) {
            log.warn("人才盘点：PowerPoint 转图异常: {}", e.getMessage());
            return false;
        }
    }

    private static String escapePs(String s) {
        return s == null ? "" : s.replace("'", "''");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static int slideCountByDir(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> s = Files.list(dir)) {
            return (int) s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png")).count();
        } catch (IOException e) {
            return 0;
        }
    }

    // ── 工具 ────────────────────────────────────────────────

    private String findExecutable(String name, String... candidates) {
        for (String c : candidates) {
            if (c != null && new File(c).isFile()) {
                return c;
            }
        }
        // PATH 查找
        String path = System.getenv("PATH");
        if (!StringUtils.hasText(path)) {
            return null;
        }
        String exe = isWindows() ? name + ".exe" : name;
        for (String dir : path.split(File.pathSeparator)) {
            if (!StringUtils.hasText(dir)) {
                continue;
            }
            File f = new File(dir, exe);
            if (f.isFile()) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }

    /** 执行外部命令，成功返回 true */
    private boolean run(List<String> cmd, Path workDir) {
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            if (workDir != null) {
                pb.directory(workDir.toFile());
            }
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            String output = drain(proc.getInputStream());
            boolean done = proc.waitFor(Math.max(30, timeoutSeconds), TimeUnit.SECONDS);
            if (!done) {
                proc.destroyForcibly();
                log.warn("人才盘点：转换命令超时 {}s: {}", timeoutSeconds, cmd.get(0));
                return false;
            }
            int code = proc.exitValue();
            if (code != 0) {
                log.warn("人才盘点：转换命令退出码={} cmd={} out={}", code, cmd.get(0),
                        output.length() > 400 ? output.substring(0, 400) : output);
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("人才盘点：执行转换命令失败: {}", e.getMessage());
            return false;
        }
    }

    private static String drain(InputStream in) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (bos.size() < 64 * 1024) {
                    bos.write(buf, 0, n);
                }
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
