package com.poi.mtrpart;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MtrPartImportExportMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void importExport_httpMultipart() throws Exception {
        Path sample = Path.of("target/mtr-test-in.xlsx");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(sample));
        byte[] bytes = Files.readAllBytes(sample);
        MockMultipartFile file = new MockMultipartFile("file", "in.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        mockMvc.perform(multipart("/mtr-part/import-export").file(file))
                .andExpect(status().isOk());
    }
}
