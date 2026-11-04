package com.pva.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

@Service
public class QuarterlyReportPptExportService {

    private final QuarterlyReportService quarterlyReportService;
    private final QuarterlyReportTemplateStore templateStore;

    public QuarterlyReportPptExportService(
            QuarterlyReportService quarterlyReportService, QuarterlyReportTemplateStore templateStore) {
        this.quarterlyReportService = quarterlyReportService;
        this.templateStore = templateStore;
    }

    public byte[] export(int year, String quarterKey) throws IOException {
        Map<String, Object> pack = quarterlyReportService.reportPack(year, quarterKey);
        try (InputStream in = templateStore.openTemplate();
                XMLSlideShow ppt = new XMLSlideShow(in);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            List<XSLFSlide> slides = ppt.getSlides();
            if (slides.size() < 6) {
                throw new IOException("PPT 模板至少需要 6 页幻灯片，当前 " + slides.size() + " 页");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> fee = (Map<String, Object>) pack.get("fee");
            @SuppressWarnings("unchecked")
            Map<String, Object> value = (Map<String, Object>) pack.get("value");
            @SuppressWarnings("unchecked")
            Map<String, Object> opo = (Map<String, Object>) pack.get("opo");
            @SuppressWarnings("unchecked")
            Map<String, Object> raw = (Map<String, Object>) pack.get("raw");
            @SuppressWarnings("unchecked")
            Map<String, Object> fg = (Map<String, Object>) pack.get("fg");
            @SuppressWarnings("unchecked")
            Map<String, Object> wip = (Map<String, Object>) pack.get("wip");

            QuarterlyReportPptContentWriter.writeFee(slides.get(0), fee);
            QuarterlyReportPptContentWriter.writeValue(slides.get(1), value);
            QuarterlyReportPptContentWriter.writeOpo(slides.get(2), opo);
            QuarterlyReportPptContentWriter.writeRaw(slides.get(3), raw);
            QuarterlyReportPptContentWriter.writeFg(slides.get(4), fg);
            QuarterlyReportPptContentWriter.writeWip(slides.get(5), wip);

            ppt.write(out);
            return QuarterlyReportPptxRepair.patchTableRowHeights(out.toByteArray());
        }
    }
}
