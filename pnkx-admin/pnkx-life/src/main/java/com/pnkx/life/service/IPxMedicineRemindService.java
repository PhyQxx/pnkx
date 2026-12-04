package com.pnkx.life.service;

import java.util.Map;

/**
 * 家庭药箱-效期/低库存提醒Service接口
 *
 * @author phy
 * @date 2026/12/03
 */
public interface IPxMedicineRemindService {

    /**
     * 扫描全部在用药品：
     * 1. 效期分级提醒（d90/d30/d7/expired，级别推进才发，防重发）；
     * 2. 低库存预警（阈值触发，7天内不重复）；
     * 命中后聚合为一条摘要，通过 邮件（飞书 webhook 由邮件服务内置开关附带）+ 站内通知 投递。
     *
     * @return 本轮投递的提醒条数（0=无事发生）
     */
    Map<String, Object> scan();
}
