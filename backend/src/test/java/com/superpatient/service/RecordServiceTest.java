package com.superpatient.service;

import com.superpatient.dto.RecordCreateRequest;
import com.superpatient.dto.ValueItem;
import com.superpatient.entity.ExamIndicator;
import com.superpatient.entity.ExamValue;
import com.superpatient.entity.User;
import com.superpatient.exception.BusinessException;
import com.superpatient.mapper.CategoryMapper;
import com.superpatient.mapper.IndicatorMapper;
import com.superpatient.mapper.RecordMapper;
import com.superpatient.mapper.UserMapper;
import com.superpatient.mapper.ValueMapper;
import com.superpatient.util.CurrentHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 校验 isAbnormal 的判定规则：0=正常 1=偏高 2=偏低
 */
@ExtendWith(MockitoExtension.class)
class RecordServiceTest {
    @Mock private org.springframework.context.ApplicationEventPublisher events;

    @Mock private com.superpatient.mapper.UploadFileMapper uploads;
    @Mock private RecordMapper recordMapper;
    @Mock private ValueMapper valueMapper;
    @Mock private UserMapper userMapper;
    @Mock private IndicatorMapper indicatorMapper;
    @Mock private CategoryMapper categoryMapper;
    @Mock private ReferenceRangeService referenceRangeService;

    @InjectMocks private RecordService recordService;


    private final java.util.Map<Integer, ExamIndicator> indicatorPool = new java.util.HashMap<>();

    /** 同时为 findById 和 findByIds 打桩：保存链路走批量查询 */
    private void stubIndicator(ExamIndicator ind) {
        indicatorPool.put(ind.getId(), ind);
        org.mockito.Mockito.lenient().when(indicatorMapper.findById(ind.getId())).thenReturn(ind);
    }

    @BeforeEach
    void setUp() {
        CurrentHolder.setCurrentId(1L);
        org.mockito.Mockito.lenient().when(indicatorMapper.findByIds(org.mockito.ArgumentMatchers.anyCollection()))
                .thenAnswer(inv -> {
                    java.util.Collection<Integer> ids = inv.getArgument(0);
                    return ids.stream().map(indicatorPool::get)
                            .filter(java.util.Objects::nonNull)
                            .collect(java.util.stream.Collectors.toList());
                });

    }

    @AfterEach
    void tearDown() {
        CurrentHolder.remove();
    }

    @Test
    void flagsValuesOutsideIndicatorRange() {
        stubIndicator(indicator(1, "4", "10"));   // 低于下限
        stubIndicator(indicator(2, "4", "10"));   // 区间内
        stubIndicator(indicator(3, "4", "10"));   // 高于上限
        stubIndicator(indicator(4, "4", "10"));   // 恰好等于上限

        recordService.create(request(
                item(1, "3.2"),
                item(2, "6.8"),
                item(3, "12.0"),
                item(4, "10.0")));

        assertEquals(List.of(2, 0, 1, 0), capturedAbnormalFlags());
    }

    @Test
    void treatsIndicatorWithoutRangeAsNormal() {
        stubIndicator(indicator(5, null, null));

        recordService.create(request(item(5, "999")));

        assertEquals(List.of(0), capturedAbnormalFlags());
    }

    @Test
    void reportRangeOverridesIndicatorDefault() {
        stubIndicator(indicator(1, "4", "10"));
        ValueItem item = item(1, "3.2");
        item.setRefMin(new BigDecimal("3"));
        item.setRefMax(new BigDecimal("5"));

        recordService.create(request(item));

        ExamValue saved = capturedValues().get(0);
        assertEquals(0, saved.getIsAbnormal(), "按报告区间 3~5 判断，3.2 属正常");
        assertEquals(0, new BigDecimal("3").compareTo(saved.getRefMin()));
        assertEquals(0, new BigDecimal("5").compareTo(saved.getRefMax()));
        assertEquals("report", saved.getRefSource());
    }

    @Test
    void writesRecordUnderCurrentUser() {
        stubIndicator(indicator(1, "4", "10"));

        recordService.create(request(item(1, "6.8")));

        ArgumentCaptor<com.superpatient.entity.ExamRecord> captor =
                ArgumentCaptor.forClass(com.superpatient.entity.ExamRecord.class);
        verify(recordMapper).insert(captor.capture());
        assertEquals(1L, captor.getValue().getUserId(), "记录直接挂在当前登录用户上");
    }

    @Test
    void rejectsValueForAnotherUsersPrivateIndicator() {
        ExamIndicator foreign = indicator(9, "4", "10");
        foreign.setOwnerId(999L);
        stubIndicator(foreign);

        BusinessException e = assertThrows(BusinessException.class,
                () -> recordService.create(request(item(9, "6.8"))));
        assertTrue(e.getMessage().contains("无权"));
    }

    @Test
    void keepsRangeSourceWhenCandidateCameFromRule() {
        stubIndicator(indicator(1, "4", "10"));
        ValueItem it = item(1, "6.8");
        it.setRefMin(new BigDecimal("3.9"));
        it.setRefMax(new BigDecimal("6.1"));
        it.setRefSource("rule");

        recordService.create(request(it));

        ExamValue v = capturedValues().get(0);
        assertEquals("rule", v.getRefSource(),
                "规则推算出来的区间不能被标成「报告标注」");
    }

    @Test
    void snapshotsRangeWhenRuleComesFromStandard() {
        stubIndicator(indicator(1, null, null));
        when(referenceRangeService.resolveBatch(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Map.of(1, new ReferenceRangeService.Resolved(
                        new BigDecimal("3.5"), new BigDecimal("9.5"), "3.5-9.5", "WS/T 405-2012")));

        recordService.create(request(item(1, "9.8")));

        ExamValue v = capturedValues().get(0);
        assertEquals("WS/T 405-2012", v.getRefSource(), "国标来源也要落快照，不能只认字面量 rule");
        assertEquals(0, new BigDecimal("3.5").compareTo(v.getRefMin()));
        assertEquals(1, v.getIsAbnormal(), "9.8 > 9.5 应判偏高");
    }

    @Test
    void rejectsBlankExamDate() {
        RecordCreateRequest request = request();
        request.setExamDate("");

        BusinessException e = assertThrows(BusinessException.class,
                () -> recordService.create(request));
        assertTrue(e.getMessage().contains("请选择检查日期"));
    }

    @Test
    void rejectsFutureExamDate() {
        RecordCreateRequest request = request();
        request.setExamDate("2099-01-01T10:00:00");

        BusinessException e = assertThrows(BusinessException.class,
                () -> recordService.create(request));
        assertTrue(e.getMessage().contains("不能晚于今天"));
    }

    @Test
    void rejectsMixedCategoriesAndDuplicates() {
        stubIndicator(indicator(1, null, null));
        var mixed = request(item(1, "1"));
        mixed.setCategoryId(2);
        assertThrows(BusinessException.class, () -> recordService.create(mixed));
        assertThrows(BusinessException.class, () -> recordService.create(request(item(1, "1"), item(1, "2"))));
    }

    @Test
    void validatesEveryReportImageAndPreservesOrder() {
        var request = request();
        var owned = new com.superpatient.entity.UploadFile();
        owned.setUserId(1L);
        when(uploads.findById(1L)).thenReturn(owned);
        request.setImageUrls(List.of("/api/files/1", "/api/files/2"));
        assertThrows(BusinessException.class, () -> recordService.create(request));
        when(uploads.findById(2L)).thenReturn(owned);
        recordService.create(request);
        var saved = ArgumentCaptor.forClass(com.superpatient.entity.ExamRecord.class);
        verify(recordMapper).insert(saved.capture());
        assertEquals("/api/files/1,/api/files/2", saved.getValue().getImageUrl());
    }

    private List<ExamValue> capturedValues() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ExamValue>> captor = ArgumentCaptor.forClass(List.class);
        verify(valueMapper).batchInsert(captor.capture());
        return captor.getValue();
    }

    private List<Integer> capturedAbnormalFlags() {
        return capturedValues().stream().map(ExamValue::getIsAbnormal).toList();
    }

    private RecordCreateRequest request(ValueItem... items) {
        RecordCreateRequest request = new RecordCreateRequest();
        request.setCategoryId(1);
        request.setExamDate("2026-01-01T10:00:00");
        request.setValues(List.of(items));
        return request;
    }

    private ValueItem item(int indicatorId, String value) {
        ValueItem item = new ValueItem();
        item.setIndicatorId(indicatorId);
        item.setValueDecimal(new BigDecimal(value));
        return item;
    }

    private ExamIndicator indicator(int id, String min, String max) {
        ExamIndicator indicator = new ExamIndicator();
        indicator.setId(id);
        indicator.setCategoryId(1);
        indicator.setName("指标" + id);
        indicator.setValueType("number");
        indicator.setStatus(1);
        indicator.setNormalMin(min == null ? null : new BigDecimal(min));
        indicator.setNormalMax(max == null ? null : new BigDecimal(max));
        return indicator;
    }
}