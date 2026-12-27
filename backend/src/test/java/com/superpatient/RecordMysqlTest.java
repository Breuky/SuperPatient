package com.superpatient;

import com.superpatient.dto.*;
import com.superpatient.mapper.*;
import com.superpatient.service.RecordService;
import com.superpatient.util.CurrentHolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:${SP_TEST_PORT}/super_patient?allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=root", "spring.datasource.password=${SP_TEST_PASSWORD}",
        "app.agent.enabled=false"
})
@EnabledIfEnvironmentVariable(named = "SP_TEST_PORT", matches = "[0-9]+")
@Transactional
class RecordMysqlTest {
    @Autowired JdbcTemplate db;
    @Autowired RecordService records;
    @Autowired ValueMapper values;
    @Autowired FollowUpMapper followUps;

    @Test
    void dateBoundaryAndFollowUpLifecycle() {
        db.update("INSERT INTO user(username,password_hash) VALUES (UUID(), 'fixture')");
        Long userId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        var ind = db.queryForMap("SELECT id, category_id FROM exam_indicator WHERE status=1 AND value_type='number' LIMIT 1");
        int id = ((Number) ind.get("id")).intValue();
        int category = ((Number) ind.get("category_id")).intValue();
        CurrentHolder.setCurrentId(userId);
        try {
            var first = create(category, id, "2025-01-01T23:59:59", "5");
            var second = create(category, id, "2025-01-02T00:00", "12");
            var page = records.list(userId, category, null, "2025-01-01");
            assertEquals(1, page.size());
            assertEquals(first, page.getFirst().getId());
            var points = values.findByUserIdAndIndicatorId(userId, id, null, "2025-01-01");
            assertEquals(1, points.size());
            assertNotNull(points.getFirst().getExamDate());
            assertEquals("report", records.detail(second).getValues().getFirst().getRefSource());
            assertEquals(1, followUps.findPending(userId).size());
            assertTrue(records.delete(second));
            assertTrue(followUps.findPending(userId).isEmpty());
            assertTrue(records.delete(first));
            assertTrue(followUps.findPending(userId).isEmpty());
        } finally {
            CurrentHolder.remove();
        }
    }

    private Long create(int category, int indicator, String date, String value) {
        var request = new RecordCreateRequest();
        request.setCategoryId(category);
        request.setExamDate(date);
        var item = new ValueItem();
        item.setIndicatorId(indicator);
        item.setValueDecimal(new BigDecimal(value));
        item.setRefMin(BigDecimal.ZERO);
        item.setRefMax(BigDecimal.TEN);
        request.setValues(List.of(item));
        return records.create(request).getId();
    }
}
