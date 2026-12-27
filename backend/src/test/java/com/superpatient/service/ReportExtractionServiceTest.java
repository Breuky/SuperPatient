package com.superpatient.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.superpatient.dto.ExtractResultVO;
import com.superpatient.entity.ExamIndicator;
import com.superpatient.exception.BusinessException;
import com.superpatient.extract.IndicatorMatcher;
import com.superpatient.llm.LlmVisionClient;
import com.superpatient.mapper.IndicatorMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportExtractionServiceTest {

    private static final String MODEL_OUTPUT = """
            {"examDate":"2026-03-28","hospital":"市第一人民医院","items":[
              {"name":"HGB","value":"12.5","unit":"g/dL","refText":"12.0-16.0"},
              {"name":"白细胞计数","value":"3.2","unit":"10^9/L","refText":"4.0-10.0"},
              {"name":"葡萄糖","value":"5.2","unit":"mmol/L","refText":"3.9-6.1"},
              {"name":"嗜酸性粒细胞百分比","value":"2.1","unit":"%","refText":"0.4-8.0"}
            ]}
            """;

    @Mock private FileService fileService;
    @Mock private IndicatorMapper indicatorMapper;
    @Mock private com.superpatient.mapper.UserMapper userMapper;
    @Mock private com.superpatient.mapper.ValueMapper valueMapper;
    @Mock private ReferenceRangeService referenceRangeService;
    @Mock private LlmVisionClient llm;

    private ReportExtractionService service;

    @BeforeEach
    void setUp() {
        service = new ReportExtractionService(fileService, indicatorMapper, userMapper, valueMapper,
                referenceRangeService, new IndicatorMatcher(), llm, new ObjectMapper());
    }

    @Test
    void turnsModelOutputIntoReviewableCandidates() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn(MODEL_OUTPUT);
        when(llm.displayName()).thenReturn("mock");

        ExtractResultVO result = service.parse("/api/files/1", 1);

        assertEquals("2026-03-28", result.getExamDate());
        assertEquals("市第一人民医院", result.getHospital());
        assertEquals("mock", result.getEngine());
        assertEquals(3, result.getCandidates().size());
        assertEquals(1, result.getUnmatched().size());
        assertEquals("嗜酸性粒细胞百分比", result.getUnmatched().get(0).getRawName());

        ExtractResultVO.Candidate hgb = result.getCandidates().get(0);
        assertEquals(1, hgb.getIndicatorId());
        assertEquals("alias", hgb.getMatchType());
        assertEquals(0, new BigDecimal("125").compareTo(hgb.getValueDecimal()), "g/dL 应换算为 g/L");
        assertEquals(0, new BigDecimal("120").compareTo(hgb.getRefMin()), "参考区间要跟着一起换算");
        assertEquals(0, new BigDecimal("160").compareTo(hgb.getRefMax()));
        assertEquals(0, hgb.getIsAbnormal());
        assertNotNull(hgb.getWarning());
        assertEquals("HGB", hgb.getRawName());
        assertEquals("g/L", hgb.getUnit());
        assertEquals("report", hgb.getRefSource(), "报告印了区间，来源应是 report");

        ExtractResultVO.Candidate wbc = result.getCandidates().get(1);
        assertEquals(2, wbc.getIsAbnormal(), "3.2 低于 4.0 应为偏低");

        ExtractResultVO.Candidate glu = result.getCandidates().get(2);
        assertEquals(0, new BigDecimal("3.9").compareTo(glu.getRefMin()), "refText 应被解析成上下限");
        assertEquals(0, new BigDecimal("6.1").compareTo(glu.getRefMax()));
    }

    @Test
    void fallsBackToIndicatorDefaultRangeWhenReportHasNone() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn("""
                {"items":[{"name":"白细胞计数","value":"11.0","unit":"10^9/L"}]}
                """);
        when(llm.displayName()).thenReturn("mock");

        ExtractResultVO.Candidate c = service.parse("/api/files/1", 1).getCandidates().get(0);

        assertEquals(0, new BigDecimal("4").compareTo(c.getRefMin()));
        assertEquals(1, c.getIsAbnormal());
        assertEquals("default", c.getRefSource(), "既没报告区间也没规则时，来源是 default");
    }

    @Test
    void marksRuleAsSourceWhenReportHasNoRange() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn("""
                {"items":[{"name":"白细胞计数","value":"11.0","unit":"10^9/L"}]}
                """);
        when(llm.displayName()).thenReturn("mock");
        when(referenceRangeService.resolve(anyInt(), any()))
                .thenReturn(new ReferenceRangeService.Resolved(
                        new BigDecimal("4.0"), new BigDecimal("10.0"), null, "rule"));

        ExtractResultVO.Candidate c = service.parse("/api/files/1", 1).getCandidates().get(0);

        assertEquals("rule", c.getRefSource(), "规则算出来的区间不能标成报告标注");
    }

    @Test
    void acceptsJsonWrappedInCodeFence() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn("```json\n{\"items\":[]}\n```");
        when(llm.displayName()).thenReturn("mock");

        assertTrue(service.parse("/api/files/1", 1).getCandidates().isEmpty());
    }

    @Test
    void rejectsResponseWithoutItems() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn("{\"error\":\"quota exceeded\"}");
        when(llm.displayName()).thenReturn("mock");

        assertThrows(BusinessException.class, () -> service.parse("/api/files/1", 1));
    }

    @Test
    void keepsOneValuePerIndicatorWhenReportHasTwoRowsForIt() throws Exception {
        stubImageAndPool();
        when(llm.extract(any(), any(), any())).thenReturn("""
                {"items":[
                  {"name":"RDW","value":"50.1","unit":"fL","refText":"39.0-46.0"},
                  {"name":"RDW","value":"13.7","unit":"%","refText":"11.0-14.5"}
                ]}
                """);
        when(llm.displayName()).thenReturn("mock");

        ExtractResultVO result = service.parse("/api/files/1", 1);

        assertEquals(1, result.getCandidates().size(), "同一个指标在一次检查里只能留一条");
        assertEquals(4, result.getCandidates().get(0).getIndicatorId());
        assertEquals("%", result.getCandidates().get(0).getUnit(), "保留单位与指标库一致的那条");
    }

    @Test
    void rejectsForeignImageUrl() {
        assertThrows(BusinessException.class, () -> service.parse("https://evil.example.com/a.png", 1));
    }

    @Test
    void parseBytesNeverTouchesStoredFile() throws Exception {
        stubPool();
        when(llm.extract(any(), any(), any())).thenReturn("""
                {"items":[{"name":"WBC","value":"6.2","unit":"10^9/L","refText":"4-10"}]}
                """);
        when(llm.displayName()).thenReturn("mock");

        ExtractResultVO result = service.parseBytes(new byte[]{9, 9, 9}, "image/jpeg", 1, false);

        assertEquals(1, result.getCandidates().size());
        // 关键：不读取、不写入任何已存储文件
        verify(fileService, never()).load(anyLong());
    }

    @Test
    void preservesNumbersQualifiersAndDefaultUnits() {
        stubPool();
        when(llm.extract(any(), any(), any())).thenReturn("""
            {"items":[{"name":"HGB","value":"12.5","unit":"g/dL"},
                      {"name":"WBC","value":"<0.04"},
                      {"name":"extra1","value":"123","unit":"g/L"},
                      {"name":"extra2","value":"12.5"},
                      {"name":"extra3","value":"12.5 g/L"}]}
            """);
        var result = service.parseBytes(new byte[0], "image/png", 1, false);
        var hgb = result.getCandidates().getFirst();
        assertEquals(0, hgb.getRefMin().compareTo(new BigDecimal("120")));
        assertEquals(0, hgb.getIsAbnormal());
        assertEquals("<0.04", result.getCandidates().get(1).getValueText());
        assertNull(result.getCandidates().get(1).getValueDecimal());
        assertEquals("123", result.getUnmatched().get(0).getRawValue());
        assertEquals("12.5", result.getUnmatched().get(1).getRawValue());
        assertNull(result.getUnmatched().get(1).getRawUnit());
        assertEquals("g/L", result.getUnmatched().get(2).getRawUnit());
    }

    @Test
    void resolvesRuleOnExamDateWithoutRescalingRule() {
        stubPool();
        var user = new com.superpatient.entity.User();
        user.setBirthDate(java.time.LocalDate.of(2000, 3, 10));
        when(userMapper.findById(any())).thenReturn(user);
        when(referenceRangeService.resolve(1, new ReferenceRangeService.UserContext(null, 19)))
                .thenReturn(new ReferenceRangeService.Resolved(new BigDecimal("100"), null, null, "rule"));
        when(llm.extract(any(), any(), any())).thenReturn("""
            {"examDate":"2020-03-09","items":[{"name":"HGB","value":"12.5","unit":"g/dL"}]}
            """);
        var row = service.parseBytes(new byte[0], "image/png", 1, false).getCandidates().getFirst();
        assertEquals("rule", row.getRefSource());
        assertEquals(new BigDecimal("100"), row.getRefMin());
        assertNull(row.getRefMax());
    }

    private void stubPool() {
        when(valueMapper.findLatestValues(any())).thenReturn(List.of());
        when(indicatorMapper.findVisibleByCategory(anyInt(), any())).thenReturn(List.of(
                indicator(1, "血红蛋白", "HGB,Hb", "g/L", "120", "160"),
                indicator(2, "白细胞计数", "WBC", "10^9/L", "4", "10"),
                indicator(3, "葡萄糖", "GLU", "mmol/L", "3.9", "6.1"),
                indicator(4, "红细胞分布宽度", "RDW", "%", "11", "14.5")
        ));
    }

    /** 走 imageUrl 的路径需要一张已存储的图片；解析内存字节的用例不需要 */
    private void stubImageAndPool() throws Exception {
        stubPool();
        when(fileService.load(anyLong()))
                .thenReturn(new FileService.FileContent(new ByteArrayResource(new byte[]{1, 2, 3}), "image/png"));
    }

    private ExamIndicator indicator(int id, String name, String aliases, String unit, String min, String max) {
        ExamIndicator indicator = new ExamIndicator();
        indicator.setId(id);
        indicator.setName(name);
        indicator.setAliases(aliases);
        indicator.setUnit(unit);
        indicator.setValueType("number");
        indicator.setNormalMin(new BigDecimal(min));
        indicator.setNormalMax(new BigDecimal(max));
        return indicator;
    }
}
