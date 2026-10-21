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

    /**
     * 月、日、序号组成的次序。不能对版本号做字符串比较：{@code 923001} 会排在 {@code 1012001} 前面。
     * 号里没有年份，只在构建时间相同或缺失时作次序。
     */
    public static long chronologyRank(String version) {
        if (!StringUtils.hasText(version)) {
            return 0L;
        }
        java.util.regex.Matcher matcher = PATTERN.matcher(version.trim());
        if (!matcher.matches()) {
            return 0L;
        }
        int month = Integer.parseInt(matcher.group(1));
        int day = Integer.parseInt(matcher.group(2));
        int seq = Integer.parseInt(matcher.group(3));
        return month * 100_000L + day * 1_000L + seq;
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
