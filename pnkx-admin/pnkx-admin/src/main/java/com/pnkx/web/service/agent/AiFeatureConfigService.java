package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.ai.mapper.PxAiModelConfigMapper;
import com.pnkx.common.constant.Constants;
import com.pnkx.common.core.redis.RedisCache;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One atomic system parameter; each request keeps an immutable snapshot across worker threads. */
@Service
public class AiFeatureConfigService {
  public static final String KEY = "ai.agent.features";
  private static final Set<String> FIELDS =
      Set.of(
          "revision",
          "readOnlyEnabled",
          "planningEnabled",
          "conversationEnabled",
          "supplyQueriesEnabled",
          "financeQueriesEnabled",
          "supplyPlanningEnabled",
          "extendedQueries",
          "extendedPlanning",
          "userIds",
          "modelIds",
          "maxIters",
          "maxToolCalls",
          "maxContextChars",
          "maxContextMessages",
          "keepTurns");
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final Environment env;
  private final PxAiModelConfigMapper models;
  private final Map<AiRequestContext, Settings> requests = new WeakHashMap<>();

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private RedisCache redis;

  public record Settings(
      long revision,
      boolean readOnlyEnabled,
      boolean planningEnabled,
      boolean conversationEnabled,
      boolean supplyQueriesEnabled,
      boolean financeQueriesEnabled,
      boolean supplyPlanningEnabled,
      String extendedQueries,
      String extendedPlanning,
      String userIds,
      String modelIds,
      int maxIters,
      int maxToolCalls,
      int maxContextChars,
      int maxContextMessages,
      int keepTurns) {}

  public AiFeatureConfigService(
      JdbcTemplate db,
      PlatformTransactionManager manager,
      Environment env,
      PxAiModelConfigMapper models) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.env = env;
    this.models = models;
  }

  public Settings forRequest(AiRequestContext context) {
    synchronized (requests) {
      var found = requests.get(context);
      if (found != null) return found;
    }
    Settings fresh = current();
    synchronized (requests) {
      return requests.computeIfAbsent(context, key -> fresh);
    }
  }

  public Settings current() {
    var rows =
        db.queryForList(
            "select config_id,config_value from sys_config where config_key=? order by config_id",
            KEY);
    if (rows.size() > 1) throw new ServiceException("AI功能参数重复，请联系管理员处理");
    return decode(rows.isEmpty() ? "{}" : (String) rows.getFirst().get("config_value"));
  }

  public Settings save(JSONObject input) {
    requireManager();
    if (input == null || !input.keySet().equals(FIELDS))
      throw new ServiceException("AI功能配置字段不完整或包含未知字段");
    Settings validated = decode(input.toJSONString());
    if (validated.readOnlyEnabled()) {
      if (validated.modelIds().isBlank()) throw new ServiceException("请至少选择一个已验证工具调用能力的启用模型");
      for (String id : validated.modelIds().split(",")) {
        var model = models.selectPxAiModelConfigById(Long.parseLong(id));
        if (model == null
            || Boolean.TRUE.equals(model.getDelFlag())
            || !"1".equals(model.getIsEnabled()))
          throw new ServiceException("所选Agent模型不存在或未启用，请刷新模型列表");
      }
    }
    Settings saved =
        tx.execute(
            status -> {
              var rows =
                  db.queryForList(
                      "select config_id,config_value from sys_config where config_key=? for update",
                      KEY);
              if (rows.size() != 1) throw new ServiceException("请先完成AI功能配置数据库迁移");
              Settings previous = decode((String) rows.getFirst().get("config_value"));
              if (previous.revision() != validated.revision())
                throw new ServiceException("配置已被其他人修改，请重新加载后再保存");
              JSONObject value = JSON.parseObject((String) rows.getFirst().get("config_value"));
              value.putAll(JSON.parseObject(JSON.toJSONString(validated)));
              value.put("revision", Math.addExact(previous.revision(), 1));
              String json = value.toJSONString();
              if (json.length() > 2048) throw new ServiceException("功能配置内容过长，请缩短用户或模型名单");
              db.update(
                  "update sys_config set config_value=?,update_by=?,update_time=now() where"
                      + " config_id=?",
                  json,
                  SecurityUtils.getUserId(),
                  rows.getFirst().get("config_id"));
              return decode(json);
            });
    // Runtime reads bypass Redis, so all instances see committed settings without a stale local
    // cache.
    if (redis != null)
      try {
        redis.deleteObject(Constants.SYS_CONFIG_KEY + KEY);
      } catch (Exception error) {
        org.slf4j.LoggerFactory.getLogger(getClass())
            .warn("AI settings saved; system parameter cache invalidation failed");
      }
    return saved;
  }

  public static void requireManager() {
    var login = SecurityUtils.getLoginUser();
    if (login.getUser() == null
        || (!SecurityUtils.isAdmin(login.getUser().getUserId())
            && (login.getPermissions() == null
                || Collections.disjoint(
                    login.getPermissions(), Set.of("*:*:*", "system:config:edit")))))
      throw new org.springframework.security.access.AccessDeniedException("仅系统参数管理员可管理全局AI功能配置");
  }

  private Settings decode(String json) {
    try {
      JSONObject value = JSON.parseObject(json);
      if (value == null) throw new IllegalArgumentException();
      JSONObject merged = defaults();
      merged.putAll(value);
      return new Settings(
          number(merged, "revision", 0, Long.MAX_VALUE),
          bool(merged, "readOnlyEnabled"),
          bool(merged, "planningEnabled"),
          bool(merged, "conversationEnabled"),
          bool(merged, "supplyQueriesEnabled"),
          bool(merged, "financeQueriesEnabled"),
          bool(merged, "supplyPlanningEnabled"),
          domains(merged, "extendedQueries"),
          domains(merged, "extendedPlanning"),
          csv(merged, "userIds", true),
          csv(merged, "modelIds", false),
          (int) number(merged, "maxIters", 1, 6),
          (int) number(merged, "maxToolCalls", 1, 16),
          (int) number(merged, "maxContextChars", 8000, 200000),
          (int) number(merged, "maxContextMessages", 8, 256),
          (int) number(merged, "keepTurns", 1, 20));
    } catch (Exception invalid) {
      throw new ServiceException("AI功能配置格式无效，请检查布尔开关、名单和数值范围");
    }
  }

  private JSONObject defaults() {
    JSONObject value = new JSONObject();
    value.put("revision", 0);
    value.put(
        "readOnlyEnabled", env.getProperty("ai.agent.read-only.enabled", Boolean.class, false));
    value.put(
        "planningEnabled", env.getProperty("ai.agent.planning.enabled", Boolean.class, false));
    value.put(
        "conversationEnabled",
        env.getProperty("ai.agent.conversation.enabled", Boolean.class, false));
    value.put(
        "supplyQueriesEnabled",
        env.getProperty("ai.agent.supply-query.enabled", Boolean.class, false));
    value.put(
        "extendedQueries",
        env.getProperty("ai.agent.extended.queries", "reminder,reading,medicine,assignment"));
    value.put(
        "extendedPlanning",
        env.getProperty(
            "ai.agent.extended.planning",
            "reminder,reading,finance,inventory,supply,assignment,export"));
    value.put(
        "supplyPlanningEnabled",
        env.getProperty("ai.agent.supply-planning.enabled", Boolean.class, false));
    value.put(
        "financeQueriesEnabled",
        env.getProperty("ai.agent.finance-query.enabled", Boolean.class, false));
    value.put("userIds", env.getProperty("ai.agent.read-only.user-ids", ""));
    value.put("modelIds", env.getProperty("ai.agent.read-only.model-ids", ""));
    value.put("maxIters", env.getProperty("ai.agent.read-only.max-iters", Integer.class, 4));
    value.put(
        "maxToolCalls", env.getProperty("ai.agent.read-only.max-tool-calls", Integer.class, 8));
    value.put(
        "maxContextChars",
        env.getProperty("ai.agent.conversation.max-context-chars", Integer.class, 48000));
    value.put(
        "maxContextMessages",
        env.getProperty("ai.agent.conversation.max-context-messages", Integer.class, 64));
    value.put("keepTurns", env.getProperty("ai.agent.conversation.keep-turns", Integer.class, 4));
    return value;
  }

  public static final Set<String> DOMAINS =
      Set.of(
          "reminder",
          "reading",
          "medicine",
          "assignment",
          "finance",
          "inventory",
          "supply",
          "export");

  public boolean queryEnabled(AiRequestContext context, String domain) {
    var settings = forRequest(context);
    if (!settings.readOnlyEnabled()) return false;
    return switch (domain) {
      case "finance" -> settings.financeQueriesEnabled();
      case "inventory", "supply" -> settings.supplyQueriesEnabled();
      default -> contains(settings.extendedQueries(), domain);
    };
  }

  public boolean planEnabled(AiRequestContext context, String domain) {
    var settings = forRequest(context);
    return settings.readOnlyEnabled()
        && settings.planningEnabled()
        && contains(settings.extendedPlanning(), domain)
        && (domain.equals("export") || queryEnabled(context, domain));
  }

  private static boolean contains(String csv, String value) {
    return Arrays.asList(csv.split(",")).contains(value);
  }

  private static String domains(JSONObject input, String key) {
    if (!(input.get(key) instanceof String csv) || csv.length() > 160)
      throw new IllegalArgumentException();
    if (csv.isBlank()) return "";
    var names = new TreeSet<String>();
    for (String name : csv.split(",", -1)) {
      if (!DOMAINS.contains(name.trim())) throw new IllegalArgumentException();
      names.add(name.trim());
    }
    return String.join(",", names);
  }

  private static boolean bool(JSONObject input, String key) {
    if (!(input.get(key) instanceof Boolean value)) throw new IllegalArgumentException();
    return value;
  }

  private static long number(JSONObject input, String key, long min, long max) {
    if (!(input.get(key) instanceof Number n)) throw new IllegalArgumentException();
    long value = new java.math.BigDecimal(n.toString()).longValueExact();
    if (value < min || value > max) throw new IllegalArgumentException();
    return value;
  }

  private static String csv(JSONObject input, String key, boolean star) {
    if (!(input.get(key) instanceof String raw) || raw.length() > 64)
      throw new IllegalArgumentException();
    String value = raw.trim();
    if (value.isEmpty() || (star && value.equals("*"))) return value;
    Set<String> ids = new LinkedHashSet<>();
    for (String part : value.split(",", -1)) {
      String id = part.trim();
      if (!id.matches("[1-9][0-9]{0,18}") || Long.parseLong(id) <= 0)
        throw new IllegalArgumentException();
      ids.add(id);
    }
    return String.join(",", ids);
  }
}
