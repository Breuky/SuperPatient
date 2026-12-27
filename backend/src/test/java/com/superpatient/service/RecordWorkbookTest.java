package com.superpatient.service;

import com.superpatient.dto.RecordDetailVO;
import com.superpatient.dto.ValueVO;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import static org.junit.jupiter.api.Assertions.*;

class RecordWorkbookTest {
    @Test
    void workbookSupportsTextQualifiersAndDoesNotWriteFormulas() throws Exception {
        var report = new RecordDetailVO();
        var v = new ValueVO();
        v.setIndicatorName("=A1 & B2");
        v.setValueText("<0.04");
        report.setValues(List.of(v));
        var xml = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        int parts = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(RecordWorkbook.export(report)))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                var document = xml.parse(new ByteArrayInputStream(zip.readAllBytes()));
                if (entry.getName().equals("xl/worksheets/sheet1.xml")) {
                    assertTrue(document.getDocumentElement().getTextContent().contains("<0.04"));
                    assertEquals(0, document.getElementsByTagName("f").getLength());
                }
                parts++;
            }
        }
        assertEquals(5, parts);
    }
}
