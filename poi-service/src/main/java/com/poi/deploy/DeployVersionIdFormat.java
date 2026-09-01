package com.poi.deploy;

import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 版本号：月(1-2位) + 日(2位) + 当日序号(3位)，如 831001 */
public final class DeployVersionIdFormat {

    private static final Pattern PATTERN =
            Pattern.compile("^([1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])(\\d{3})$");

    private DeployVersionIdFormat() {
    }

    public static boolean isValid(String version) {
        return StringUtils.hasText(version) && PATTERN.matcher(version.trim()).matches();
    }

    public static void requireValid(String version) {
        if (!isValid(version)) {
            throw new IllegalArgumentException("非法版本号: " + version + "（格式：月+日+001，如 831001）");
        }
    }

    public static String dayPrefix(LocalDate date) {
        return date.getMonthValue() + String.format("%02d", date.getDayOfMonth());
    }

    public static String nextVersionId(Path releasesDir, LocalDate date) {
        String prefix = dayPrefix(date);
        int maxSeq = 0;
        if (Files.isDirectory(releasesDir)) {
            try (Stream<Path> stream = Files.list(releasesDir)) {
                maxSeq = stream
                        .filter(Files::isDirectory)
                        .map(p -> p.getFileName().toString())
                        .filter(name -> name.startsWith(prefix) && name.length() == prefix.length() + 3)
                        .map(name -> name.substring(prefix.length()))
                        .filter(seq -> seq.matches("\\d{3}"))
                        .map(Integer::parseInt)
                        .max(Comparator.naturalOrder())
                        .orElse(0);
            } catch (Exception ignored) {
            }
        }
        int next = maxSeq + 1;
        if (next > 999) {
            throw new IllegalStateException("当日版本序号已满 (999)");
        }
        return prefix + String.format("%03d", next);
    }
}
