package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.ai.AiRequestContext;
import com.pnkx.common.constant.Constants;
import com.pnkx.common.core.redis.RedisCache;
import com.pnkx.common.exception.ServiceException;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 新 Agent 能力总开关（ai.agent.capabilities）。与旧 ai.agent.features 分参数、分 revision、
 * 分上限保存；默认全部关闭，空名单不开放。新配置名单只能进一步收窄旧查询 Agent 权限，
 * 不能扩大。旧配置缺失本参数时按「关闭新功能」处理。
 */
@Service
public class AiCapabilitiesService {
  public static final String KEY = "ai.agent.capabilities";
  private static final int MAX_CHARS = 8192;
  static final Set<String> FIELDS =
      Set.of(
          "schemaVersion",
          "revision",
          "reportEnabled",
          "analysisEnabled",
          "knowledgeEnabled",
          "structuredEnabled",
          "dependentPlansEnabled",
          "channelAssistantEnabled",
          "channelPublicIds",
          "preferencesEnabled",
          "hybridRetrievalEnabled",
          "userIds",
          "profileModelIds");
  private static final Set<String> PROFILE_KEYS = Set.of("report", "knowledge", "structured");

  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final Environment env;
  private final Map<AiRequestContext, Capabilities> requests = new WeakHashMap<>();

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private RedisCache redis;

  public record Capabilities(
      long schemaVersion,
      long revision,
      boolean reportEnabled,
      boolean analysisEnabled,
      boolean knowledgeEnabled,
      boolean structuredEnabled,
      boolean dependentPlansEnabled,
      boolean channelAssistantEnabled,
      String channelPublicIds,
      boolean preferencesEnabled,
      boolean hybridRetrievalEnabled,
      String userIds,
      String reportModelId,
      String knowledgeModelId,
      String structuredModelId) {

    /** 名单语义：空名单不开放；'*' 仅表示名单内全量用户，不扩大到未绑定渠道主体。 */
    public boolean userAllowed(String userId) {
      if (userIds == null || userIds.isBlank() || userId == null) return false;
      if ("*".equals(userIds.trim())) return true;
      return java.util.Arrays.asList(userIds.split(",")).contains(userId);
    }
  }

  public AiCapabilitiesService(JdbcTemplate db, PlatformTransactionManager manager, Environment env) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.env = env;
  }

  /** 请求启动时读取一致快照，跨线程传递不可变值；不在每次工具调用中重读不同版本。 */
  public Capabilities forRequest(AiRequestContext context) {
    synchronized (requests) {
      Capabilities found = requests.get(context);
      if (found != null) return found;
    }
    Capabilities fresh = current();
    synchronized (requests) {
      return requests.computeIfAbsent(context, key -> fresh);
    }
  }

  public Capabilities current() {
    var rows =
        db.queryForList("select config_value from sys_config where config_key=? order by config_id", KEY);
    if (rows.size() > 1) throw new ServiceException("AI能力参数重复，请联系管理员处理");
    return decode(rows.isEmpty() ? "{}" : String.valueOf(rows.getFirst().get("config_value")));
  }

  /** 与写入口白名单一致的 JSON 布局；读写同形，前端原样回传即可通过字段校验。 */
  public JSONObject toConfig(Capabilities c) {
    JSONObject value = new JSONObject();
    value.put("schemaVersion", c.schemaVersion());
    value.put("revision", c.revision());
    value.put("reportEnabled", c.reportEnabled());
    value.put("analysisEnabled", c.analysisEnabled());
    value.put("knowledgeEnabled", c.knowledgeEnabled());
    value.put("structuredEnabled", c.structuredEnabled());
    value.put("dependentPlansEnabled", c.dependentPlansEnabled());
    value.put("channelAssistantEnabled", c.channelAssistantEnabled());
    java.util.List<String> channelIds = new java.util.ArrayList<>();
    for (String id : c.channelPublicIds().split(",", -1)) {
      if (!id.isBlank()) channelIds.add(id);
    }
    value.put("channelPublicIds", channelIds);
    value.put("preferencesEnabled", c.preferencesEnabled());
    value.put("hybridRetrievalEnabled", c.hybridRetrievalEnabled());
    value.put("userIds", c.userIds() == null ? "" : c.userIds());
    JSONObject profileModelIds = new JSONObject();
    profileModelIds.put("report", c.reportModelId() == null ? "" : c.reportModelId());
    profileModelIds.put("knowledge", c.knowledgeModelId() == null ? "" : c.knowledgeModelId());
    profileModelIds.put("structured", c.structuredModelId() == null ? "" : c.structuredModelId());
    value.put("profileModelIds", profileModelIds);
    return value;
  }

  public Capabilities save(JSONObject input) {
    AiFeatureConfigService.requireManager();
    if (input == null || !input.keySet().equals(FIELDS)) {
      if (input != null) {
        java.util.Set<String> missing = new java.util.TreeSet<>(FIELDS);
        missing.removeAll(input.keySet());
        java.util.Set<String> unknown = new java.util.TreeSet<>(input.keySet());
        unknown.removeAll(FIELDS);
        org.slf4j.LoggerFactory.getLogger(getClass())
            .info("AI能力配置保存被拒绝：缺少字段{}，未知字段{}", missing, unknown);
      }
      throw new ServiceException("AI能力配置字段不完整或包含未知字段");
    }
    Capabilities validated = decode(input.toJSONString());
    Capabilities saved =
        tx.execute(
            status -> {
              var rows =
                  db.queryForList(
                      "select config_id,config_value from sys_config where config_key=? for update", KEY);
              if (rows.size() != 1) throw new ServiceException("请先完成AI能力配置数据库迁移");
              Capabilities previous = decode((String) rows.getFirst().get("config_value"));
              if (previous.revision() != validated.revision()) {
                throw new ServiceException("配置已被其他人修改，请重新加载后再保存");
              }
              // 未知未来字段保留在库中；当前写请求已在入口拒绝未知字段。
              JSONObject value = JSON.parseObject((String) rows.getFirst().get("config_value"));
              value.putAll(toConfig(validated));
              value.put("revision", Math.addExact(previous.revision(), 1));
              String json = value.toJSONString();
              if (json.length() > MAX_CHARS) throw new ServiceException("能力配置内容过长");
              db.update(
                  "update sys_config set config_value=?,update_by=?,update_time=now() where config_id=?",
                  json,
                  String.valueOf(com.pnkx.common.utils.SecurityUtils.getUserId()),
                  ((Number) rows.getFirst().get("config_id")).longValue());
              return decode(json);
            });
    // 运行时读取绕过 Redis；删除缓存让全部实例读到已提交配置。
    if (redis != null)
      try {
        redis.deleteObject(Constants.SYS_CONFIG_KEY + KEY);
      } catch (Exception error) {
        org.slf4j.LoggerFactory.getLogger(getClass()).warn("AI能力配置已保存；系统参数缓存失效失败");
      }
    return saved;
  }

  Capabilities decode(String json) {
    try {
      JSONObject value = JSON.parseObject(json);
      if (value == null) throw new IllegalArgumentException();
      JSONObject merged = defaults();
      merged.putAll(value);
      JSONObject profileModelIds = merged.getJSONObject("profileModelIds");
      if (profileModelIds == null) profileModelIds = new JSONObject();
      for (String key : profileModelIds.keySet()) {
        if (!PROFILE_KEYS.contains(key)) throw new IllegalArgumentException();
      }
      return new Capabilities(
          number(merged, "schemaVersion", 1, Long.MAX_VALUE),
          number(merged, "revision", 0, Long.MAX_VALUE),
          bool(merged, "reportEnabled"),
          bool(merged, "analysisEnabled"),
          bool(merged, "knowledgeEnabled"),
          bool(merged, "structuredEnabled"),
          bool(merged, "dependentPlansEnabled"),
          bool(merged, "channelAssistantEnabled"),
          csvList(merged, "channelPublicIds"),
          bool(merged, "preferencesEnabled"),
          bool(merged, "hybridRetrievalEnabled"),
          csv(merged, "userIds"),
          text(profileModelIds, "report"),
          text(profileModelIds, "knowledge"),
          text(profileModelIds, "structured"));
    } catch (Exception invalid) {
      throw new ServiceException("AI能力配置格式无效，请检查布尔开关、名单和数值范围");
    }
  }

  /** 迁移负责初始化关闭值；这里提供缺失字段的解码默认。 */
  private JSONObject defaults() {
    JSONObject value = new JSONObject();
    value.put("schemaVersion", 1);
    value.put("revision", 0);
    value.put("reportEnabled", false);
    value.put("analysisEnabled", false);
    value.put("knowledgeEnabled", false);
    value.put("structuredEnabled", false);
    value.put("dependentPlansEnabled", false);
    value.put("channelAssistantEnabled", false);
    value.put("channelPublicIds", new JSONArray());
    value.put("preferencesEnabled", false);
    value.put("hybridRetrievalEnabled", false);
    value.put("userIds", "");
    JSONObject profileModelIds = new JSONObject();
    profileModelIds.put("report", "");
    profileModelIds.put("knowledge", "");
    profileModelIds.put("structured", "");
    value.put("profileModelIds", profileModelIds);
    return value;
  }

  private static boolean bool(JSONObject input, String key) {
    if (!(input.get(key) instanceof Boolean flag)) throw new IllegalArgumentException();
    return flag;
  }

  private static long number(JSONObject input, String key, long min, long max) {
    if (!(input.get(key) instanceof Number raw)) throw new IllegalArgumentException();
    long value = new java.math.BigDecimal(raw.toString()).longValueExact();
    if (value < min || value > max) throw new IllegalArgumentException();
    return value;
  }

  private static String csv(JSONObject input, String key) {
    if (!(input.get(key) instanceof String raw) || raw.length() > 64) throw new IllegalArgumentException();
    String value = raw.trim();
    if (value.isEmpty() || "*".equals(value)) return value;
    Set<String> ids = new java.util.LinkedHashSet<>();
    for (String part : value.split(",", -1)) {
      String id = part.trim();
      if (!id.matches("[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
      ids.add(id);
    }
    return String.join(",", ids);
  }

  private static String csvList(JSONObject input, String key) {
    if (!(input.get(key) instanceof JSONArray array)) throw new IllegalArgumentException();
    Set<String> ids = new java.util.LinkedHashSet<>();
    for (int i = 0; i < array.size(); i++) {
      String id = String.valueOf(array.get(i));
      if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException();
      ids.add(id);
    }
    return String.join(",", ids);
  }

  private static String text(JSONObject input, String key) {
    String value = input.getString(key);
    return value == null ? "" : value.trim();
  }
}
