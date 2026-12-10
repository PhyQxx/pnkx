package com.pnkx.web.service.report;

import com.pnkx.common.exception.ServiceException;
import com.pnkx.life.mapper.PxAiReportRecordMapper;
import com.pnkx.life.service.report.ReportSubscriptionPort;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.Map;

/** 报告订阅实现：owner 一律来自服务端身份；revision 比较防并发覆盖；停订立即生效。 */
@Service
public class AgentReportSubscriptionService implements ReportSubscriptionPort {

    private final TransactionTemplate tx;

    @Resource
    private PxAiReportRecordMapper reportRecords;

    public AgentReportSubscriptionService(PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public Map<String, Object> get(long ownerUserId) {
        Map<String, Object> row = reportRecords.selectSubscription(ownerUserId);
        if (row == null) {
            Map<String, Object> defaults = new HashMap<>();
            defaults.put("ownerId", ownerUserId);
            defaults.put("enabled", false);
            defaults.put("period", "week");
            defaults.put("reportType", "summary");
            defaults.put("deliveryEnabled", false);
            defaults.put("revision", 0L);
            return defaults;
        }
        return view(row);
    }

    @Override
    public Map<String, Object> update(long ownerUserId, SubscriptionInput input) {
        return tx.execute(status -> {
            reportRecords.ensureSubscription(ownerUserId);
            Map<String, Object> row = reportRecords.selectSubscription(ownerUserId);
            long currentRevision = ((Number) row.get("revision")).longValue();
            if (input.revision() != currentRevision) {
                throw new ServiceException("订阅已被修改，请刷新后重试");
            }
            boolean enabled = input.enabled() != null ? input.enabled() : truth(row.get("enabled"));
            boolean delivery = input.deliveryEnabled() != null
                    ? input.deliveryEnabled() : truth(row.get("deliveryEnabled"));
            // 未开启投递的完整私人报告默认不外发；两者独立控制。
            if (delivery) {
                enabled = input.enabled() != null ? input.enabled() : truth(row.get("enabled"));
            }
            String period = input.period() != null ? input.period()
                    : String.valueOf(row.get("period"));
            String reportType = input.reportType() != null ? input.reportType()
                    : String.valueOf(row.get("reportType"));
            int updated = reportRecords.updateSubscription(ownerUserId, enabled, period, reportType,
                    delivery, currentRevision);
            if (updated == 0) throw new ServiceException("订阅已被修改，请刷新后重试");
            return get(ownerUserId);
        });
    }

    private static Map<String, Object> view(Map<String, Object> row) {
        Map<String, Object> view = new HashMap<>();
        view.put("ownerId", row.get("ownerId"));
        view.put("enabled", truth(row.get("enabled")));
        view.put("period", row.get("period"));
        view.put("reportType", row.get("reportType"));
        view.put("deliveryEnabled", truth(row.get("deliveryEnabled")));
        view.put("revision", ((Number) row.get("revision")).longValue());
        return view;
    }

    private static boolean truth(Object value) {
        return Boolean.TRUE.equals(value) || (value instanceof Number number && number.intValue() != 0);
    }
}
