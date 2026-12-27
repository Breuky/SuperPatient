package com.superpatient.service;

import com.superpatient.dto.TrendVO;
import com.superpatient.dto.TrendableIndicatorVO;
import com.superpatient.entity.ExamIndicator;
import com.superpatient.entity.ExamValue;
import com.superpatient.mapper.IndicatorMapper;
import com.superpatient.mapper.UserMapper;
import com.superpatient.mapper.ValueMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TrendService {

    private final ValueMapper valueMapper;
    private final IndicatorMapper indicatorMapper;
    private final UserMapper userMapper;
    private final ReferenceRangeService referenceRangeService;

    public TrendVO getTrends(Long userId, Integer indicatorId, String startDate, String endDate) {
        ExamIndicator ind = indicatorMapper.findById(indicatorId);
        // 别人的私有指标当作不存在，避免拿到别人的指标名与参考区间
        if (ind == null || !ind.isVisibleTo(userId)) return null;

        List<ExamValue> values = valueMapper.findByUserIdAndIndicatorId(
                userId, indicatorId, startDate, endDate);

        var user = userMapper.findById(userId);
        var rules = new java.util.HashMap<ReferenceRangeService.UserContext,
                java.util.Optional<ReferenceRangeService.Resolved>>();
        TrendVO vo = new TrendVO();
        TrendVO.TrendIndicator ti = new TrendVO.TrendIndicator();
        ti.setId(ind.getId());
        ti.setName(ind.getName());
        ti.setUnit(ind.getUnit());
        ti.setNormalMin(ind.getNormalMin());
        ti.setNormalMax(ind.getNormalMax());
        vo.setIndicator(ti);

        List<TrendVO.TrendPoint> points = new ArrayList<>();
        for (ExamValue v : values) {
            TrendVO.TrendPoint p = new TrendVO.TrendPoint();
            p.setRecordId(v.getRecordId());
            p.setValue(v.getValueDecimal());
            p.setIsAbnormal(v.getIsAbnormal());
            p.setExamDate(v.getExamDate() != null
                    ? v.getExamDate().format(DateTimeFormatter.ISO_LOCAL_DATE)
                    : null);
            boolean hasSnapshot = v.getRefMin() != null || v.getRefMax() != null;
            var ctx = ReferenceRangeService.UserContext.of(user,
                    v.getExamDate() == null ? null : v.getExamDate().toLocalDate());
            var rule = hasSnapshot ? null : rules.computeIfAbsent(ctx, key -> java.util.Optional.ofNullable(
                    referenceRangeService.resolve(ind.getId(), key))).orElse(null);
            p.setRefMin(hasSnapshot ? v.getRefMin() : rule != null ? rule.min() : ind.getNormalMin());
            p.setRefMax(hasSnapshot ? v.getRefMax() : rule != null ? rule.max() : ind.getNormalMax());
            p.setRefSource(hasSnapshot ? (v.getRefSource() == null ? "report" : v.getRefSource())
                    : rule == null ? "default" : rule.source());
            p.setRefText(v.getRefText());
            points.add(p);
        }
        vo.setPoints(points);
        return vo;
    }

    /**
     * 以「有数值记录」为准，而不是「当前启用」：指标被禁用或从公共库摘掉后，
     * 用户的历史趋势仍然要能打开。
     */
    public List<TrendableIndicatorVO> getTrendableIndicators(Long userId) {
        return valueMapper.findTrendableIndicators(userId);
    }
}
