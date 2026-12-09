package com.pnkx.web.service.operation;

import com.pnkx.common.exception.ServiceException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 聊天历史：保存和返回本人展示消息；AgentState 由独立服务管理。
 * 会话由客户端生成编号；服务端按会话聚合并派生标题。
 */
@Service
public class AiChatHistoryService {
  private final JdbcTemplate db;
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pnkx.web.service.agent.AgentConversationService conversations;

  public AiChatHistoryService(JdbcTemplate db) {
    this.db = db;
  }

  private void requireSession(String sessionId) {
    if (sessionId == null || !sessionId.matches("[A-Za-z0-9_-]{1,64}"))
      throw new ServiceException("会话编号无效");
  }

  public Map<String, Object> append(String owner, String sessionId, String role, String content, String planId) {
    return append(owner, sessionId, role, content, planId, null);
  }

  public Map<String, Object> append(String owner, String sessionId, String role, String content, String planId, String turnId) {
    requireSession(sessionId);
    if (owner == null || owner.isBlank()) throw new ServiceException("需要有效用户");
    if (!Set.of("user", "assistant").contains(role)) throw new ServiceException("消息角色无效");
    if (content == null || content.isBlank()) throw new ServiceException("消息内容不能为空");
    if (planId != null && !planId.matches("[A-Za-z0-9_-]{1,64}")) throw new ServiceException("计划编号无效");
    if (turnId != null && !turnId.matches("[A-Za-z0-9_-]{1,64}")) throw new ServiceException("请求编号无效");
    final String text = content.length() > 50000 ? content.substring(0, 50000) : content;
    java.util.function.Supplier<Map<String,Object>> insert = () -> insert(owner,sessionId,role,text,planId,turnId);
    return conversations == null ? insert.get() : conversations.historyWrite(owner,sessionId,turnId,insert);
  }

  private Map<String,Object> insert(String owner,String sessionId,String role,String content,String planId,String turnId) {
    var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
    db.update(connection -> {
      var statement = connection.prepareStatement(turnId == null
              ? "insert into px_ai_chat_message(owner_id,session_id,role,content,plan_id) values(?,?,?,?,?)"
              : "insert into px_ai_chat_message(owner_id,session_id,role,content,plan_id,turn_id) values(?,?,?,?,?,?) on duplicate key update id=LAST_INSERT_ID(id)",
              java.sql.Statement.RETURN_GENERATED_KEYS);
      statement.setString(1,owner);statement.setString(2,sessionId);statement.setString(3,role);
      statement.setString(4,content);statement.setString(5,planId);
      if(turnId!=null)statement.setString(6,turnId);
      return statement;
    }, key);
    return Map.of("id",java.util.Objects.requireNonNull(key.getKey()).longValue());
  }

  /** 升序返回本人会话消息；beforeId 提供时返回更早一段，用于向上翻页。 */
  public List<Map<String, Object>> messages(String owner, String sessionId, Long beforeId, int limit) {
    requireSession(sessionId);
    int size = Math.min(Math.max(limit, 1), 100);
    List<Object> args = new ArrayList<>(List.of(owner, sessionId));
    String where = "owner_id=? and session_id=?";
    if (beforeId != null) {
      where += " and id<?";
      args.add(beforeId);
    }
    args.add(size);
    var rows =
        db.queryForList(
            "select id,role,content,plan_id,create_time from px_ai_chat_message where "
                + where
                + " order by id desc limit ?",
            args.toArray());
    Collections.reverse(rows);
    return rows;
  }

  /** 最近会话列表：标题取会话内第一条用户消息前 20 字。 */
  public List<Map<String, Object>> sessions(String owner) {
    return sessions(owner, null);
  }

  public List<Map<String, Object>> sessions(String owner, Long beforeId) {
    List<Object> args = new ArrayList<>(List.of(owner));
    String cursor = beforeId == null ? "" : " having max(id)<?";
    if (beforeId != null) args.add(beforeId);
    var rows = db.queryForList(
        "select session_id,count(*) total,max(id) last_id,max(create_time) last_time from px_ai_chat_message"
            + " where owner_id=? group by session_id" + cursor + " order by max(id) desc limit 30", args.toArray());
    List<Map<String, Object>> out = new ArrayList<>();
    for (var row : rows) {
      String sessionId = (String) row.get("session_id");
      String title =
          db.queryForObject(
              "select content from px_ai_chat_message where owner_id=? and session_id=? and"
                  + " role='user' order by id limit 1",
              String.class,
              owner,
              sessionId);
      Map<String, Object> item = new HashMap<>();
      item.put("sessionId", sessionId);
      item.put("title", truncate(title));
      item.put("total", row.get("total"));
      item.put("lastId", row.get("last_id"));
      item.put("lastTime", row.get("last_time"));
      out.add(item);
    }
    return out;
  }

  private String truncate(String text) {
    if (text == null || text.isBlank()) return "新对话";
    String trimmed = text.trim();
    return trimmed.length() <= 20 ? trimmed : trimmed.substring(0, 20) + "…";
  }

  public int clear(String owner, String sessionId) {
    requireSession(sessionId);
    java.util.function.IntSupplier remove = () -> db.update(
        "delete from px_ai_chat_message where owner_id=? and session_id=?", owner, sessionId);
    return conversations == null ? remove.getAsInt() : conversations.clear(owner,sessionId,remove);
  }
}
