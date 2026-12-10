package com.pnkx.life.service.report;

import java.util.Map;

/**
 * 报告订阅契约（life 模块持有，admin 提供实现）。订阅必须由用户在设置页显式启用；
 * 停订后任务不再生成、不再投递，旧路径回退不受影响。
 */
public interface ReportSubscriptionPort {

    /** 本人订阅视图；无订阅行时返回带默认关闭值的结构。 */
    Map<String, Object> get(long ownerUserId);

    /**
     * 更新本人订阅；revision 冲突拒绝。只允许 enabled/period/reportType/deliveryEnabled 字段。
     */
    Map<String, Object> update(long ownerUserId, SubscriptionInput input);

    record SubscriptionInput(Boolean enabled, String period, String reportType,
                             Boolean deliveryEnabled, long revision) {
        public SubscriptionInput {
            if (period != null && !"week".equals(period) && !"month".equals(period) && !"year".equals(period)) {
                throw new IllegalArgumentException("订阅周期只支持 week/month/year");
            }
            if (reportType != null && !"summary".equals(reportType) && !"expense".equals(reportType)
                    && !"mood".equals(reportType)) {
                throw new IllegalArgumentException("订阅报告类型无效");
            }
        }
    }
}
