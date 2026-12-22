package com.pva.mrp.mps;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 机种产销「项目」Sheet 一次抽取结果：时间列轴 + 单元格长表。 */
public final class MpsProjectSheetExtractBundle {

    private final List<PeriodColumn> periods;
    private final List<MpsProjectSheetLongExtract.LongRow> rows;

    public MpsProjectSheetExtractBundle(List<PeriodColumn> periods,
            List<MpsProjectSheetLongExtract.LongRow> rows) {
        this.periods = periods != null ? periods : Collections.emptyList();
        this.rows = rows != null ? rows : Collections.emptyList();
    }

    public List<PeriodColumn> getPeriods() {
        return periods;
    }

    public List<MpsProjectSheetLongExtract.LongRow> getRows() {
        return rows;
    }

    public static final class PeriodColumn {
        private final int colOrd;
        private final String timeLabel;
        private final LocalDate bucketStart;

        public PeriodColumn(int colOrd, String timeLabel, LocalDate bucketStart) {
            this.colOrd = colOrd;
            this.timeLabel = timeLabel;
            this.bucketStart = bucketStart;
        }

        public int getColOrd() {
            return colOrd;
        }

        public String getTimeLabel() {
            return timeLabel;
        }

        public LocalDate getBucketStart() {
            return bucketStart;
        }
    }
}