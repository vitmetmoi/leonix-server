package com.example.myapp.features.sitelock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class SiteRouteLockServiceTest {
    @Autowired
    private SiteRouteLockService service;

    @Test
    void routesAreUnlockedByDefaultAndCanBeLockedWithPresetReason() {
        var initial = service.get("/studio/sales");
        assertFalse(initial.isLocked());

        var updated = service.update("/studio/sales", new SiteRouteLockDtos.UpdateRequest("/studio/sales", true, "UPDATING"));
        assertTrue(updated.isLocked());
        assertEquals("UPDATING", updated.getReasonCode());
    }

    @Test
    void rejectsUnknownRouteAndReason() {
        assertThrows(IllegalArgumentException.class, () -> service.get("/studio/unknown"));
        assertThrows(IllegalArgumentException.class, () -> service.update("/studio/sales", new SiteRouteLockDtos.UpdateRequest("/studio/sales", true, "OTHER")));
    }
}
