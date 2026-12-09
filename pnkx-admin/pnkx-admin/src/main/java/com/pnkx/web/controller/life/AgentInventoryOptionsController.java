package com.pnkx.web.controller.life;

import com.pnkx.common.core.domain.AjaxResult;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.agent.AgentDomainSources;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/agent-business")
public class AgentInventoryOptionsController {
  private final AgentDomainSources sources;

  public AgentInventoryOptionsController(AgentDomainSources sources) {
    this.sources = sources;
  }

  @GetMapping("/inventory-options")
  public AjaxResult options(
      @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String id) {
    return AjaxResult.success(
        sources.query(
            "inventory",
            Map.of(
                "id",
                id,
                "keyword",
                keyword,
                "parentId",
                "",
                "state",
                "all",
                "startDate",
                "",
                "endDate",
                "",
                "page",
                1,
                "pageSize",
                20),
            SecurityUtils.getUserId()));
  }
}
