package com.pnkx.web.service.operation;

import com.pnkx.common.exception.ServiceException;
import com.alibaba.fastjson.JSONObject;
import com.pnkx.life.service.impl.ShoppingWorkflowService;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** 执行结果的行快照：按列生成稳定指纹，供撤销前核对目标未被后续编辑。 */
final class RowSnapshots {
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

  private RowSnapshots() {}

  /** 行指纹：忽略更新人/更新时间，删除标志按未删除计（软删与恢复不改变业务内容）。 */
  static String fingerprint(Map<String, Object> row) {
    JSONObject copy = new JSONObject(true);
    copy.putAll(row);
    copy.remove("update_by");
    copy.remove("update_time");
    if (copy.containsKey("del_flag")) copy.put("del_flag", 0);
    return ShoppingWorkflowService.hash(copy.toJSONString());
  }

  /** 行是否已逻辑删除；兼容驱动把 TINYINT(1) 读成布尔或数字两种情况。 */
  static boolean deleted(Map<String, Object> row) {
    Object flag = row.get("del_flag");
    if (flag instanceof Boolean value) return value;
    if (flag instanceof Number value) return value.intValue() != 0;
    return flag != null && "1".equals(String.valueOf(flag));
  }

  /** 数据库时间列转 yyyy-MM-dd HH:mm:ss（系统时区），用于存进结果快照。 */
  static String timeText(Object value) {
    if (value instanceof Timestamp time) return TIME.format(time.toLocalDateTime());
    if (value instanceof LocalDateTime time) return TIME.format(time);
    if (value instanceof java.util.Date date)
      return TIME.format(date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
    throw new ServiceException("时间格式异常，无法保存快照");
  }
}
