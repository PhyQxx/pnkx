package com.pnkx.web.service.agent;

import com.pnkx.ai.AiClient;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.common.core.redis.RedisCache;
import com.pnkx.life.service.*;
import com.pnkx.web.service.search.GlobalSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiApplicationWiringTest {
    @Configuration(proxyBeanMethods=false)
    @Import({AiClient.class, LifeAssistantAgent.class, LifeReadTools.class})
    static class Config {}
    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class)
            .withInitializer(context -> {
                var beans = context.getBeanFactory();
                beans.registerSingleton("aiModelConfigMapper", mock(PxAiModelConfigMapper.class));
                beans.registerSingleton("redisCache", mock(RedisCache.class));
                beans.registerSingleton("search", mock(GlobalSearchService.class));
                beans.registerSingleton("budgets", mock(IPxBookkeepingBudgetService.class));
                beans.registerSingleton("records", mock(IPxBookkeepingRecordService.class));
                beans.registerSingleton("calendar", mock(CalendarAggregateService.class));
            });
    @Test void defaultSwitchIsOffAndTypedAllowlistsBind() {
        var request=AiRequestContext.create("7","s","r",false,Duration.ofSeconds(3));
        runner.run(context->{
            assertNull(context.getStartupFailure());
            assertFalse(context.getBean(LifeAssistantAgent.class).eligible(request,1L,"chat",null));
        });
        runner.withPropertyValues("ai.agent.read-only.enabled=true", "ai.agent.read-only.user-ids=7,8",
                "ai.agent.read-only.model-ids=1,2").run(context->{
            assertNull(context.getStartupFailure());
            assertTrue(context.getBean(LifeAssistantAgent.class).eligible(request,1L,"chat",null));
            assertFalse(context.getBean(LifeAssistantAgent.class).eligible(request,3L,"chat",null));
        });
    }
}
