package com.pnkx.web.service.operation;

import com.alibaba.fastjson2.JSONObject;

/**
 * 执行结果可自动撤销的工具：以执行时写入 result_json 的快照为依据做逆向操作
 * （改回旧值、恢复被删除的行等），与「删除刚创建的对象」的创建型撤销并存。
 * <p>
 * 工具在 run() 里把执行后状态写入结果（如 afterHash / before），撤销前先核对目标仍处于
 * 该状态，被后续编辑过就拒绝，避免覆盖用户之后的修改。
 */
public interface CompensatingTool {

  /** 是否支持该 sourceType（执行结果里的 sourceType）的撤销 */
  boolean supportsCompensation(String sourceType);

  /**
   * 撤销前校验：目标存在、属于本人，且仍处于本次执行后的状态。
   *
   * @param sourceType 执行结果里的 sourceType
   * @param result     步骤执行结果
   * @param owner      计划所有者
   * @param lock       true 时锁定目标行（执行撤销前）
   */
  void checkCompensation(String sourceType, JSONObject result, String owner, boolean lock);

  /** 执行逆向操作；调用前必须已通过 checkCompensation(lock=true)。 */
  void compensate(String sourceType, JSONObject result, String owner);
}
