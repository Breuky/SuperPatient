package com.superpatient.service;

import com.superpatient.dto.RecordDetailVO;
import org.springframework.web.util.HtmlUtils;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 单表 OOXML。文字使用 inlineStr，永远不作为公式执行。 */
public final class RecordWorkbook {
    private RecordWorkbook() {}

    public static byte[] export(RecordDetailVO report) throws IOException {
        var rows = new StringBuilder();
        row(rows, "检查日期", report.getExamDate(), "分类", report.getCategoryName());
        row(rows, "医院", report.getHospital(), "医生", report.getDoctor());
        row(rows, "备注", report.getNotes());
        row(rows, "指标", "结果", "单位", "下限", "上限", "区间来源", "偏离标记");
        for (var v : report.getValues()) {
            row(rows, v.getIndicatorName(), v.getValueDecimal() != null ? v.getValueDecimal() : v.getValueText(),
                    v.getUnit(), v.getNormalMin(), v.getNormalMax(), v.getRefSource(),
                    v.getIsAbnormal() == null || v.getIsAbnormal() == 0 ? "—" : v.getAbnormalText());
        }
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            part(zip, "[Content_Types].xml", """
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                </Types>""");
            String rel = """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/%s" Target="%s"/>
                </Relationships>""";
            part(zip, "_rels/.rels", rel.formatted("officeDocument", "xl/workbook.xml"));
            part(zip, "xl/_rels/workbook.xml.rels", rel.formatted("worksheet", "worksheets/sheet1.xml"));
            part(zip, "xl/workbook.xml", """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="检查结果" sheetId="1" r:id="rId1"/></sheets>
                </workbook>""");
            part(zip, "xl/worksheets/sheet1.xml", """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <cols><col min="1" max="7" width="26" customWidth="1"/></cols>
                  <sheetData>%s</sheetData>
                </worksheet>""".formatted(rows));
        }
        return bytes.toByteArray();
    }

    private static void row(StringBuilder out, Object... cells) {
        out.append("<row>");
        for (Object cell : cells) {
            if (cell instanceof Number) out.append("<c><v>").append(cell).append("</v></c>");
            else {
                String text = cell == null ? "" : cell.toString().replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");
                out.append("<c t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(HtmlUtils.htmlEscape(text, "UTF-8")).append("</t></is></c>");
            }
        }
        out.append("</row>");
    }

    private static void part(ZipOutputStream zip, String path, String data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
