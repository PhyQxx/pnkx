package com.pnkx.web.service.agent;

import com.pnkx.life.service.impl.PxBookkeepingAiService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** C08 部分：结构化解析的金额校验——非法金额不改 0、不自动入账。 */
class BookkeepingStructuredValidationTest {

    @Test
    void 合法金额保留原刻度() {
        assertEquals("21", PxBookkeepingAiService.validMoney("21"));
        assertEquals("21.50", PxBookkeepingAiService.validMoney("21.50"));
        assertEquals("0.01", PxBookkeepingAiService.validMoney("0.01"));
        assertEquals("1234.56", PxBookkeepingAiService.validMoney(" 1234.56 "));
    }

    @Test
    void 非法金额返回null不默认为零() {
        assertNull(PxBookkeepingAiService.validMoney(null));
        assertNull(PxBookkeepingAiService.validMoney(""));
        assertNull(PxBookkeepingAiService.validMoney("abc"));
        assertNull(PxBookkeepingAiService.validMoney("-5"));
        assertNull(PxBookkeepingAiService.validMoney("1.234"));
    }
}
