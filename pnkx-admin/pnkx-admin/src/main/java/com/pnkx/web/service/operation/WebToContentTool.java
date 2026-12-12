package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 把已收藏的网页转成笔记、菜谱或书单条目。转换结果由 WebToContentHandler 生成，放在 payload 里；
 * 入库复用各自的创建工具（校验与撤销齐备），所以结果里的 sourceType 是目标的类型（note / recipe / book）。
 * 只处理本人已抓取成功的剪藏，不现场抓取；执行前复核正文指纹，重抓导致正文变化就要求重新发起。
 */
@Service
public class WebToContentTool {
  public static final String CODE = "web_to_content.convert";
  static final String KIND = "web_article";
  /** px_web_article.fetch_status：1 = 正文抓取成功 */
  public static final String FETCHED = "1";
  /** 送进模型的正文上限，沿用 content_publish 的长文阈值 */
  public static final int MAX_SOURCE = 6000;
  static final Set<String> ACTIONS = Set.of("to_note", "to_recipe", "to_reading");

  private final JdbcTemplate db;
  private final LocalCreateTools localCreates;
  private final BookMutationTool bookMutations;

  public WebToContentTool(
      JdbcTemplate db, LocalCreateTools localCreates, BookMutationTool bookMutations) {
    this.db = db;
    this.localCreates = localCreates;
    this.bookMutations = bookMutations;
  }

  public boolean supports(String code) {
    return CODE.equals(code);
  }

  /** 目标对应的入库工具 */
  static String targetCode(String action) {
    return switch (action) {
      case "to_note" -> "note.create";
      case "to_recipe" -> "recipe.create";
      case "to_reading" -> "book.create";
      default -> throw new ServiceException("不支持的转换目标");
    };
  }

  public static String targetLabel(String action) {
    return switch (action) {
      case "to_note" -> "笔记";
      case "to_recipe" -> "菜谱";
      case "to_reading" -> "书单条目";
      default -> throw new ServiceException("不支持的转换目标");
    };
  }

  /** 正文指纹（SHA-256） */
  public static String sourceHash(String contentText) {
    return ShoppingWorkflowService.hash(contentText == null ? "" : contentText);
  }

  /** 截断后的正文 */
  public record Source(String text, boolean truncated) {}

  /** 超过上限的正文只取前一段并注明，避免长文转换残缺却不自知 */
  public static Source limit(String text, int max) {
    String body = text == null ? "" : text;
    if (body.length() <= max) return new Source(body, false);
    return new Source(body.substring(0, max) + "\n\n（长文已截断，仅保留前 " + max + " 字）", true);
  }

  public void validate(String code, JSONObject a, String owner, boolean lock) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    String action = a.getString("action");
    if (!ACTIONS.contains(action)) throw new ServiceException("不支持的转换目标");
    Long articleId = a.getLong("articleId");
    if (articleId == null) throw new ServiceException("请指定要转换的网页");
    List<Map<String, Object>> rows =
        db.queryForList(
            "select id, create_by, fetch_status, content_text from px_web_article"
                + " where id=? and del_flag='0'"
                + (lock ? " for update" : ""),
            articleId);
    Map<String, Object> row = rows.isEmpty() ? null : rows.get(0);
    if (row == null || !owner.equals(row.get("create_by")))
      throw new ServiceException("网页不存在或无权访问");
    if (!FETCHED.equals(String.valueOf(row.get("fetch_status"))))
      throw new ServiceException("该网页的正文还没抓取成功，请稍后再转");
    // 预览时记下正文指纹；预览后被重新抓取、正文变化就不执行
    String hash = sourceHash((String) row.get("content_text"));
    String expected = a.getString("sourceHash");
    if (expected == null) a.put("sourceHash", hash);
    else if (!expected.equals(hash)) throw new ServiceException("网页正文已更新，请重新发起转换");
    JSONObject payload = a.getJSONObject("payload");
    if (payload == null) throw new ServiceException("缺少转换结果，请重新发起转换");
    // 长度与取值限制同各目标的创建工具
    String target = targetCode(action);
    if ("book.create".equals(target)) bookMutations.validate(target, payload, owner, lock);
    else localCreates.validate(target, payload, owner, lock);
  }

  public JSONObject run(String code, JSONObject a, String key, String owner) {
    if (!supports(code)) throw new ServiceException("不支持的计划工具");
    JSONObject payload = a.getJSONObject("payload");
    if (payload == null) throw new ServiceException("缺少转换结果，请重新发起转换");
    String target = targetCode(a.getString("action"));
    JSONObject result =
        "book.create".equals(target)
            ? bookMutations.run(target, payload, key, owner)
            : localCreates.run(target, payload, key, owner);
    result.put("convertedFrom", KIND);
    result.put("articleId", a.getLong("articleId"));
    result.put("targetType", target.substring(0, target.indexOf('.')));
    return result;
  }
}
