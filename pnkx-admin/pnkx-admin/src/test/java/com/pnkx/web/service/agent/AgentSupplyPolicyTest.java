package com.pnkx.web.service.agent;

import com.pnkx.life.service.LifeSupplyQueryService;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AgentSupplyPolicyTest {
    @Configuration(proxyBeanMethods=false) @Import(LifeSupplyQueryService.class) static class Config {}
    JdbcTemplate db=mock(JdbcTemplate.class);
    @BeforeEach void auth(){SecurityContextHolder.getContext().setAuthentication(LifeAssistantAgentTest.auth(7));}
    @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
    @Test void separateSwitchDefaultsOffAndRequiresExplicitEnablement() {
        var runner=new ApplicationContextRunner().withUserConfiguration(Config.class)
                .withInitializer(app->app.getBeanFactory().registerSingleton("db",db));
        runner.run(app->{assertNull(app.getStartupFailure());assertFalse(app.containsBean("com.pnkx.life.service.LifeSupplyQueryService"));assertTrue(app.getBeansOfType(LifeSupplyQueryService.class).isEmpty());});
        runner.withPropertyValues("ai.agent.supply-query.enabled=true").run(app->{assertNull(app.getStartupFailure());assertEquals(1,app.getBeansOfType(LifeSupplyQueryService.class).size());});
        runner.withPropertyValues("ai.agent.supply-query.enabled=false").run(app->assertTrue(app.getBeansOfType(LifeSupplyQueryService.class).isEmpty()));
    }
    @Test void malformedRangesIdentifiersStatesAndPagesNeverReachDatabase() {
        var service=new LifeSupplyQueryService(db);
        assertThrows(IllegalArgumentException.class,()->service.shopping(Map.of("listId","1 or 1=1","keyword","","state","all","page",1,"pageSize",2)));
        assertThrows(IllegalArgumentException.class,()->service.inventory(Map.of("keyword","","category","","flag","any","page",1,"pageSize",2)));
        assertThrows(IllegalArgumentException.class,()->service.recipes(Map.of("recipeId","","keyword","","page",1.5,"pageSize",2)));
        assertThrows(IllegalArgumentException.class,()->service.meals(Map.of("startDate","2026-12-10","endDate","2026-12-09","mealType","all","page",1,"pageSize",2)));
        verifyNoInteractions(db);
    }
}
