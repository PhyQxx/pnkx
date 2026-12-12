package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingBudget;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.service.IPxBookkeepingBudgetService;
import com.pnkx.life.service.IPxCommemorationDayService;
import com.pnkx.web.service.operation.CommemorationPreparationService;
import com.pnkx.web.service.operation.GiftIdeaMutationTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GiftPlanHandlerTest {
    private static final String OWNER = "1";
    private static final String SUGGESTIONS = """
            ```json
            [{"name":"羊绒围巾","recipient":"妈妈","occasion":"妈妈生日","budgetAmount":300,"reason":"冬天保暖"},
             {"name":"护手霜礼盒","recipient":"妈妈","occasion":"妈妈生日","budgetAmount":120,"reason":"日常好用"},
             {"name":"首饰","occasion":"","budgetAmount":"很多"},
             {"name":"第四条","occasion":"妈妈生日"}]
            ```""";

    private final AiClient ai = mock(AiClient.class);
    private final CommemorationPreparationService preparations = mock(CommemorationPreparationService.class);
    private final IPxCommemorationDayService commemorations = mock(IPxCommemorationDayService.class);
    private final IPxBookkeepingBudgetService budgets = mock(IPxBookkeepingBudgetService.class);
    private final GiftIdeaMutationTool tool = mock(GiftIdeaMutationTool.class);
    private final DataPermissionService permissions = mock(DataPermissionService.class);
    private final LocalIntentPlanService plans = mock(LocalIntentPlanService.class);
    private final AiPendingActionService pending = mock(AiPendingActionService.class);
    private final GiftPlanHandler handler = new GiftPlanHandler();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(handler, "aiClient", ai);
        ReflectionTestUtils.setField(handler, "preparations", preparations);
        ReflectionTestUtils.setField(handler, "commemorationService", commemorations);
        ReflectionTestUtils.setField(handler, "budgetService", budgets);
        ReflectionTestUtils.setField(handler, "gifts", tool);
        ReflectionTestUtils.setField(handler, "dataPermissionService", permissions);
        ReflectionTestUtils.setField(handler, "localPlans", plans);
        ReflectionTestUtils.setField(handler, "pendingActionService", pending);
        doAnswer(invocation -> {
            ((JSONObject) invocation.getArgument(0)).put("operationPlanId", "plan-1");
            return null;
        }).when(plans).prepare(any(), anyString(), anyString());
    }

    private String handle(String json) throws IOException {
        return handle(json, null);
    }

    /** suggestionResponse 非空时，第二次模型调用（生成礼物建议）返回它 */
    private String handle(String json, String suggestionResponse) throws IOException {
        var stub = when(ai.chat(anyString(), anyString()))
                .thenReturn(new JSONObject().fluentPut("content", json));
        if (suggestionResponse != null) {
            stub.thenReturn(new JSONObject().fluentPut("content", suggestionResponse));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertTrue(handler.handle("问题", new JSONObject().fluentPut("requestId", "req-1"), out));
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static Map<String, Object> day(long id, String name, String occurrence, long daysUntil) {
        Map<String, Object> day = new HashMap<>();
        day.put("id", id);
        day.put("name", name);
        day.put("occurrenceDate", occurrence);
        day.put("daysUntil", daysUntil);
        return day;
    }

    private static PxGiftIdea idea(long id, String name, String status, LocalDate occurrence) {
        PxGiftIdea idea = new PxGiftIdea();
        idea.setId(id);
        idea.setName(name);
        idea.setStatus(status);
        idea.setOccurrenceDate(java.sql.Date.valueOf(occurrence));
        idea.setCreateBy(OWNER);
        return idea;
    }

    private static PxBookkeepingBudget budget(long typeId, String remaining) {
        PxBookkeepingBudget budget = new PxBookkeepingBudget();
        budget.setTypeId(typeId);
        budget.setRemaining(new BigDecimal(remaining));
        budget.setCreateBy(OWNER);
        return budget;
    }

    /** 每年重复的「妈妈生日」，落在 10 天后 */
    private static PxCommemorationDay annualDay(long id, String owner, String name) {
        LocalDate anchor = LocalDate.now().plusDays(10);
        PxCommemorationDay day = new PxCommemorationDay();
        day.setId(id);
        day.setName(name);
        day.setDate(java.sql.Date.valueOf(LocalDate.of(2000, anchor.getMonth(), anchor.getDayOfMonth())));
        day.setRepeat(true);
        day.setDelFlag(false);
        day.setCreateBy(owner);
        return day;
    }

    /** 最近一次为该工具生成的草稿 */
    private JSONObject lastDraft(String code, String title) {
        ArgumentCaptor<JSONObject> draft = ArgumentCaptor.forClass(JSONObject.class);
        verify(plans, atLeastOnce()).prepare(draft.capture(), eq(code), eq(title));
        verify(pending, atLeastOnce()).save(eq("req-1"), eq("gift_plan"), any());
        List<JSONObject> drafts = draft.getAllValues();
        return drafts.get(drafts.size() - 1);
    }

    @Test
    void suggestCombinesUpcomingDaysWithTheBudgetAndTheNthSuggestionCanBeAdopted() throws IOException {
        when(preparations.upcoming(eq(List.of(OWNER)), eq(OWNER), any(LocalDate.class)))
                .thenReturn(List.of(day(3, "妈妈生日", "2026-12-20", 16), day(4, "结婚纪念日", "2026-12-28", 24)));
        when(budgets.getBudgetStatus(anyString())).thenReturn(List.of(budget(0, "1200"), budget(5, "80")));
        String output = handle("{\"action\":\"suggest\"}", SUGGESTIONS);

        assertTrue(output.contains("**礼物建议**（未来 30 天有 2 个纪念日）"));
        assertTrue(output.contains("1. **羊绒围巾** · 送妈妈 · 预算 300 元"));
        assertTrue(output.contains("妈妈生日 · 12-20（还有 16 天） · 冬天保暖"));
        assertTrue(output.contains("2. **护手霜礼盒** · 送妈妈 · 预算 120 元"));
        // 对不上纪念日的建议不绑定；预算写成文字的不写预算；最多 3 条
        assertTrue(output.contains("3. **首饰**"));
        assertFalse(output.contains("第四条"));
        // 只把总预算（typeId=0）的剩余给模型
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai, times(2)).chat(prompt.capture(), anyString());
        assertTrue(prompt.getAllValues().get(1).contains("预算：本月预算剩余 1200 元"));
        assertTrue(output.contains("本月预算剩余 1200 元。想采纳哪条？说“把第 1 条存下来”"));
        verifyNoInteractions(plans);

        // “把第2个建议存下来”
        String adopted = handle("{\"action\":\"add\",\"choice\":\"第 2 个建议\"}");
        JSONObject draft = lastDraft("gift.idea.create", "添加礼物想法");
        assertEquals("护手霜礼盒", draft.getString("name"));
        assertEquals("妈妈", draft.getString("recipient"));
        assertEquals(3L, draft.getLong("commemorationId"));
        assertEquals("2026-12-20", draft.getString("occurrenceDate"));
        assertEquals(new BigDecimal("120"), draft.getBigDecimal("budgetAmount"));
        assertTrue(adopted.contains("**礼物草稿（确认后加入礼物准备）**"));
        assertTrue(adopted.contains("- 纪念日：妈妈生日 · 2026-12-20（还有 16 天）"));

        assertTrue(handle("{\"action\":\"add\",\"choice\":5}").contains("刚才的建议只有 3 条，请说明要采纳第几条"));
    }

    @Test
    void suggestionsCoverGroupMembersAndHandleMissingDaysBudgetsOrGarbage() throws IOException {
        when(permissions.getVisibleUserIds("commemoration")).thenReturn(List.of(1L, 2L));
        when(preparations.upcoming(anyList(), eq(OWNER), any(LocalDate.class))).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"suggest\"}").contains("未来 30 天没有纪念日。可以直接告诉我礼物想法"));
        verify(preparations).upcoming(eq(List.of("1", "2")), eq(OWNER), any(LocalDate.class));
        verify(ai, times(1)).chat(anyString(), anyString());

        when(preparations.upcoming(anyList(), eq(OWNER), any(LocalDate.class)))
                .thenReturn(List.of(day(3, "妈妈生日", "2026-12-20", 16)));
        when(budgets.getBudgetStatus(anyString())).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"suggest\"}", "[{\"name\":\"书\"}]").contains("本月还没有设置预算"));
        assertTrue(handle("{\"action\":\"suggest\"}", "抱歉，我帮不上忙").contains("这次没能生成礼物建议"));

        doThrow(new RuntimeException("db down")).when(budgets).getBudgetStatus(anyString());
        // 只有一个纪念日时，没写 occasion 的建议直接对上它
        assertTrue(handle("{\"action\":\"suggest\"}", "[{\"name\":\"书\"}]").contains("本月预算暂时读不到"));
        assertTrue(handle("{\"action\":\"suggest\"}", "[{\"name\":\"书\"}]")
                .contains("1. **书**\ndata:   妈妈生日 · 12-20（还有 16 天）"));

        doReturn(List.of(budget(0, "-50"))).when(budgets).getBudgetStatus(anyString());
        assertTrue(handle("{\"action\":\"suggest\"}", "[{\"name\":\"书\"}]").contains("本月总预算已超支 50 元"));
        verifyNoInteractions(plans);
    }

    @Test
    void adoptingIsRejectedWhenThereIsNoRecentSuggestion() throws IOException {
        assertTrue(handle("{\"action\":\"add\",\"choice\":1}").contains("没有找到刚才的礼物建议，请先让我推荐"));
        assertTrue(handle("{\"action\":\"add\",\"choice\":\"第二个\"}").contains("请说明想送什么"));
        verifyNoInteractions(plans);
    }

    @Test
    void addResolvesTheDateFromTheCommemorationOrAsksForIt() throws IOException {
        LocalDate inTenDays = LocalDate.now().plusDays(10);
        // 本人登记的「妈妈生日」命中；群组成员的同名纪念日不参与匹配
        when(commemorations.selectPxCommemorationDayList(any()))
                .thenReturn(List.of(annualDay(3, "2", "妈妈生日"), annualDay(7, OWNER, "妈妈生日"),
                        annualDay(8, OWNER, "相识纪念日")));

        String output = handle("{\"action\":\"add\",\"name\":\"围巾\",\"recipient\":\"妈妈\","
                + "\"commemorationName\":\"妈妈生日\",\"budgetAmount\":200}");
        JSONObject draft = lastDraft("gift.idea.create", "添加礼物想法");
        assertEquals("围巾", draft.getString("name"));
        assertEquals(7L, draft.getLong("commemorationId"));
        assertEquals(inTenDays.toString(), draft.getString("occurrenceDate"));
        assertEquals(new BigDecimal("200"), draft.getBigDecimal("budgetAmount"));
        assertTrue(output.contains("- 送给：妈妈\ndata:- 纪念日：妈妈生日 · " + inTenDays + "（还有 10 天）"));
        ArgumentCaptor<PxCommemorationDay> query = ArgumentCaptor.forClass(PxCommemorationDay.class);
        verify(commemorations).selectPxCommemorationDayList(query.capture());
        assertEquals(List.of(1L), query.getValue().getParams().get("scopeUserIds"));

        // 明确说了日期就用说的日期
        handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"12-25\"}");
        assertTrue(lastDraft("gift.idea.create", "添加礼物想法").getString("occurrenceDate").matches("\\d{4}-12-25"));
        assertTrue(lastDraft("gift.idea.create", "添加礼物想法").getLong("commemorationId") == null);

        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\"}").contains("哪天送呢？请说明赠送日期"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"2020-01-01\"}")
                .contains("赠送日期 2020-01-01 已经过去了"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"下周六\"}")
                .contains("赠送日期格式应为 yyyy-MM-dd"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"2999-02-30\"}")
                .contains("赠送日期格式应为 yyyy-MM-dd"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"2999-01-01\",\"budgetAmount\":\"三百\"}")
                .contains("预算请用数字表示"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"occurrenceDate\":\"2999-01-01\",\"budgetAmount\":-1}")
                .contains("预算不能为负"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"commemorationId\":99}")
                .contains("纪念日不存在或无权访问"));
        assertTrue(handle("{\"action\":\"add\",\"commemorationName\":\"妈妈生日\"}").contains("请说明想送什么"));

        // 按编号定位时只认本人的纪念日
        when(commemorations.selectPxCommemorationDayById(3L)).thenReturn(annualDay(3, "2", "妈妈生日"));
        assertTrue(handle("{\"action\":\"add\",\"name\":\"围巾\",\"commemorationId\":3}").contains("纪念日不存在或无权访问"));

        // 一次性纪念日的日期已过：不替用户猜日期
        PxCommemorationDay passed = annualDay(5, OWNER, "毕业典礼");
        passed.setRepeat(false);
        passed.setDate(java.sql.Date.valueOf(LocalDate.now().minusDays(30)));
        when(commemorations.selectPxCommemorationDayById(5L)).thenReturn(passed);
        assertTrue(handle("{\"action\":\"add\",\"name\":\"钢笔\",\"commemorationId\":5}")
                .contains("纪念日「毕业典礼」的日期已经过去了，请说明赠送日期"));
        verify(plans, times(2)).prepare(any(), eq("gift.idea.create"), anyString());
    }

    @Test
    void listShowsOpenIdeasByDateAndMentionsTheGivenOnes() throws IOException {
        when(tool.ownedIdeas(OWNER)).thenReturn(List.of(
                idea(12, "围巾", "decided", LocalDate.now().plusDays(16)),
                idea(14, "旧的", "given", LocalDate.now().minusDays(3)),
                idea(13, "护手霜", "idea", LocalDate.now().plusDays(5))));
        String output = handle("{\"action\":\"list\"}");

        assertTrue(output.contains("**礼物准备**（进行中 2 个，已送出 1 个）"));
        assertTrue(output.contains("- #13 护手霜 · " + LocalDate.now().plusDays(5) + "（还有 5 天） · 想法"));
        assertTrue(output.indexOf("#13 护手霜") < output.indexOf("#12 围巾"));
        assertTrue(output.contains("- #12 围巾 · " + LocalDate.now().plusDays(16) + "（还有 16 天） · 已定"));
        assertFalse(output.contains("#14"));

        when(tool.ownedIdeas(OWNER)).thenReturn(List.of(idea(14, "旧的", "given", LocalDate.now().minusDays(3))));
        assertTrue(handle("{\"action\":\"list\"}").contains("还没有进行中的礼物想法（已送出 1 个）"));
        when(tool.ownedIdeas(OWNER)).thenReturn(List.of());
        assertTrue(handle("{\"action\":\"list\"}").contains("还没有进行中的礼物想法。"));
        verifyNoInteractions(plans);
    }

    @Test
    void statusDraftsForwardTransitionsOnly() throws IOException {
        when(tool.ownedIdeas(OWNER)).thenReturn(List.of(
                idea(13, "围巾", "idea", LocalDate.now().plusDays(5)),
                idea(15, "羊绒围巾", "decided", LocalDate.now().plusDays(5))));

        String output = handle("{\"action\":\"status\",\"keyword\":\"围巾\",\"status\":\"purchased\"}");
        JSONObject draft = lastDraft("gift.idea.status", "更新礼物状态");
        // 名称完全相等优先于包含匹配
        assertEquals(13L, draft.getLong("ideaId"));
        assertEquals("围巾", draft.getString("name"));
        assertEquals("purchased", draft.getString("status"));
        assertTrue(output.contains("**礼物草稿（确认后更新状态）**"));
        assertTrue(output.contains("- 礼物：围巾\ndata:- 状态：想法 → 已购买"));
        assertFalse(output.contains("关联账单"));

        handle("{\"action\":\"status\",\"name\":\"羊绒\",\"status\":\"买了\"}");
        assertEquals(15L, lastDraft("gift.idea.status", "更新礼物状态").getLong("ideaId"));
        assertEquals("purchased", lastDraft("gift.idea.status", "更新礼物状态").getString("status"));

        String linked = handle("{\"action\":\"status\",\"keyword\":\"围巾\",\"status\":\"given\",\"bookkeepingRecordId\":77}");
        assertEquals(77L, lastDraft("gift.idea.status", "更新礼物状态").getLong("bookkeepingRecordId"));
        assertTrue(linked.contains("- 状态：想法 → 已送出\ndata:- 关联账单：#77"));

        assertTrue(handle("{\"action\":\"status\",\"ideaId\":15,\"status\":\"decided\"}")
                .contains("「羊绒围巾」已经是「已定」了，状态不能回退"));
        assertTrue(handle("{\"action\":\"status\",\"keyword\":\"围巾\"}")
                .contains("想把「围巾」标记为哪种状态"));
        assertTrue(handle("{\"action\":\"status\",\"keyword\":\"啤酒\",\"status\":\"purchased\"}")
                .contains("没有找到「啤酒」这个礼物想法"));
        assertTrue(handle("{\"action\":\"status\",\"ideaId\":99,\"status\":\"purchased\"}")
                .contains("礼物想法不存在或无权访问"));
        String several = handle("{\"action\":\"status\",\"keyword\":\"巾\",\"status\":\"purchased\"}");
        assertTrue(several.contains("有多个匹配的礼物想法，请说明是哪一个"));
        assertTrue(several.contains("- #13 围巾"));
        assertTrue(several.contains("- #15 羊绒围巾"));
        // 没说是哪个想法：先列出来
        assertTrue(handle("{\"action\":\"status\"}").contains("**礼物准备**（进行中 2 个）"));
    }

    @Test
    void actionsOutsideTheToolAreAnsweredAndSlotsAreUsedAsFallback() throws IOException {
        assertTrue(handle("{\"action\":\"unsupported\"}").contains("纪念日的新增和修改请到「纪念日」页面"));
        assertTrue(handle("{\"action\":\"steal\"}").contains("请说明具体要做什么"));
        assertTrue(handle("不是 JSON").contains("未能解析礼物操作"));

        when(ai.chat(anyString(), anyString())).thenReturn(new JSONObject().fluentPut("content", "不是 JSON"));
        when(tool.ownedIdeas(OWNER)).thenReturn(List.of(idea(13, "围巾", "idea", LocalDate.now().plusDays(5))));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(OWNER);
            assertTrue(handler.handle("问题", new JSONObject().fluentPut("requestId", "req-1")
                    .fluentPut("action", "status").fluentPut("ideaId", 13).fluentPut("status", "decided"), out));
        }
        JSONObject draft = lastDraft("gift.idea.status", "更新礼物状态");
        assertEquals(13L, draft.getLong("ideaId"));
        assertEquals("decided", draft.getString("status"));
        verify(plans, times(1)).prepare(any(), anyString(), anyString());
    }

    @Test
    void helpersTolerateLooseModelOutput() {
        List<JSONObject> items = GiftPlanHandler.extractObjects(
                "好的，建议如下：\n{\"name\":\"书\",\"budgetAmount\":45} 一些说明 {\"name\":\"杯子\"} 结束");
        assertEquals(List.of("书", "杯子"), items.stream().map(item -> item.getString("name")).toList());
        assertTrue(GiftPlanHandler.extractObjects("[{\"name\":\"含}括号\\\"引号\"}]").get(0).getString("name").contains("括号"));
        assertTrue(GiftPlanHandler.extractObjects(null).isEmpty());
        assertTrue(GiftPlanHandler.extractObjects("[]").isEmpty());

        LocalDate today = LocalDate.of(2026, 12, 4);
        assertEquals("2026-12-25", GiftPlanHandler.parseDate("2026-12-25", today));
        assertEquals("2026-12-25", GiftPlanHandler.parseDate("2026-12-25号", today));
        assertEquals("2026-12-25", GiftPlanHandler.parseDate("12月25日", today));
        assertEquals("2027-01-05", GiftPlanHandler.parseDate("1-5", today));
        assertEquals("2026-12-14", GiftPlanHandler.parseDate("2026-12-14", today));
        assertEquals("2026-12-14", GiftPlanHandler.parseDate("2026-12-14号", today));
        assertThrows(com.pnkx.common.exception.ServiceException.class,
                () -> GiftPlanHandler.parseDate("2026-12-03", today));
        assertThrows(com.pnkx.common.exception.ServiceException.class,
                () -> GiftPlanHandler.parseDate("2月30日", today));
        assertThrows(com.pnkx.common.exception.ServiceException.class,
                () -> GiftPlanHandler.parseDate("下周", today));

        assertEquals(2, GiftPlanHandler.choiceOf("第 2 个建议"));
        assertEquals(3, GiftPlanHandler.choiceOf(3));
        assertNull(GiftPlanHandler.choiceOf("第二个"));
        assertNull(GiftPlanHandler.choiceOf(null));
        assertEquals("已购买", GiftPlanHandler.statusLabel("purchased"));
        assertEquals("想法", GiftPlanHandler.statusLabel(null));
    }

    @Test
    void promptDescriptionDeclaresSlotsAndBoundaries() {
        String description = new GiftPlanHandler().promptDescription();
        for (String action : List.of("suggest", "add", "list", "status")) {
            assertTrue(description.contains(action), action);
        }
        assertTrue(description.contains("commemoration_day"));
        assertEquals("gift_plan", new GiftPlanHandler().intentName());
    }
}
