package com.pnkx.web.service.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pnkx.life.service.LifeSupplyQueryService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;

class AgentSupplyPolicyTest {
  JdbcTemplate db = mock(JdbcTemplate.class);

  @BeforeEach
  void auth() {
    SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(7));
  }

  @AfterEach
  void cleanup() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void runtimeSwitchRegistersAndRemovesToolsWithoutRestart() {
    var reads = new LifeReadTools(null, null, null, null);
    var features = mock(AiFeatureConfigService.class);
    org.springframework.test.util.ReflectionTestUtils.setField(
        reads, "supplyQueries", new LifeSupplyQueryService(db));
    org.springframework.test.util.ReflectionTestUtils.setField(reads, "features", features);
    when(features.forRequest(any()))
        .thenReturn(
            new AiFeatureConfigService.Settings(
                0, true, true, true, false, false, false, "", "", "7", "1", 4, 8, 48000, 64, 4),
            new AiFeatureConfigService.Settings(
                1, true, true, true, true, false, false, "", "", "7", "1", 4, 8, 48000, 64, 4));
    assertEquals(
        4,
        reads
            .forRequest(LifeAssistantAgentTest.auth(7), LifeAssistantAgentTest.context("7"), 8)
            .size());
    assertEquals(
        8,
        reads
            .forRequest(LifeAssistantAgentTest.auth(7), LifeAssistantAgentTest.context("7"), 8)
            .size());
    verifyNoInteractions(db);
  }

  @Test
  void malformedRangesIdentifiersStatesAndPagesNeverReachDatabase() {
    var service = new LifeSupplyQueryService(db);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.shopping(
                Map.of(
                    "listId",
                    "1 or 1=1",
                    "keyword",
                    "",
                    "state",
                    "all",
                    "page",
                    1,
                    "pageSize",
                    2)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.inventory(
                Map.of("keyword", "", "category", "", "flag", "any", "page", 1, "pageSize", 2)));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.recipes(Map.of("recipeId", "", "keyword", "", "page", 1.5, "pageSize", 2)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            service.meals(
                Map.of(
                    "startDate",
                    "2026-12-10",
                    "endDate",
                    "2026-12-09",
                    "mealType",
                    "all",
                    "page",
                    1,
                    "pageSize",
                    2)));
    verifyNoInteractions(db);
  }
}
