package com.pnkx.life.service.impl;

import com.pnkx.life.domain.po.PxBookkeepingRecord;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 账单疑似重复判定：同一创建人内「同日 + 同金额（按分相等）」或「备注含相同交易单号」。
 * <p>
 * 纯函数，不依赖数据库；微信账单导入预览与 AI 重复账单排查共用同一套规则。
 *
 * @author PHY
 */
public final class BookkeepingDuplicates {

    /** 备注里的交易单号标注，如“微信单号:4200…”“订单号 1234…” */
    private static final Pattern ORDER_NO = Pattern.compile(
            "(?:单号|订单号|订单编号|交易号|交易单号|流水号)\\s*[:：#]?\\s*([0-9A-Za-z-]+)");

    /** 一组疑似重复账单及命中原因 */
    public record Group(String reason, List<PxBookkeepingRecord> records) {
    }

    private BookkeepingDuplicates() {
    }

    /** 备注里的交易单号；没有标注或过短（不足 6 位，多为占位符）则为 null。 */
    public static String orderNo(String remark) {
        if (remark == null) return null;
        Matcher matcher = ORDER_NO.matcher(remark);
        if (!matcher.find()) return null;
        String order = matcher.group(1);
        return order.length() < 6 ? null : order;
    }

    /** 两条账单是否疑似重复：备注含相同交易单号，或同一天且金额按分相等。 */
    public static boolean sameBill(PxBookkeepingRecord a, PxBookkeepingRecord b) {
        if (a == null || b == null) return false;
        if (sameOrder(a, b) || sameOrder(b, a)) return true;
        return sameDayAndAmount(a, b);
    }

    /** 待导入账单是否与已有账单重复（同创建人内比对）。 */
    public static boolean matchesAny(PxBookkeepingRecord candidate, List<PxBookkeepingRecord> existing) {
        if (candidate == null || existing == null) return false;
        for (PxBookkeepingRecord record : existing) {
            if (record == null || !Objects.equals(candidate.getCreateBy(), record.getCreateBy())) continue;
            if (sameBill(candidate, record)) return true;
        }
        return false;
    }

    /**
     * 把疑似重复的账单按簇分组（A 与 B 重复、B 与 C 重复时 A/B/C 同组），只返回两条及以上的组。
     * 组内按消费时间升序，组间按组内最早消费时间倒序。
     */
    public static List<Group> group(List<PxBookkeepingRecord> records) {
        return group(records,ZoneId.systemDefault());
    }

    /** Explicit business timezone for callers whose JVM timezone may differ from the ledger. */
    public static List<Group> group(List<PxBookkeepingRecord> records,ZoneId zone) {
        Objects.requireNonNull(zone);
        int size = records == null ? 0 : records.size();
        List<Group> groups = new ArrayList<>();
        if (size < 2) return groups;
        int[] parent = new int[size];
        String[] orders = new String[size];
        Map<String, List<Integer>> byOrder = new HashMap<>();
        Map<String, List<Integer>> byDayAmount = new HashMap<>();
        for (int i = 0; i < size; i++) {
            parent[i] = i;
            PxBookkeepingRecord record = records.get(i);
            orders[i] = orderNo(record.getRemark());
            if (orders[i] != null) byOrder.computeIfAbsent(orders[i], key -> new ArrayList<>()).add(i);
            if (record.getPayTime() != null && record.getMoney() != null) {
                byDayAmount.computeIfAbsent(day(record.getPayTime(),zone) + "|" + cents(record.getMoney()), key -> new ArrayList<>()).add(i);
            }
        }
        // 同单号：标注了相同单号的直接成组；未标注单号的账单备注明细里出现该单号也算
        for (List<Integer> members : byOrder.values()) union(parent, members.get(0), members);
        for (Map.Entry<String, List<Integer>> entry : byOrder.entrySet()) {
            String order = entry.getKey();
            for (int i = 0; i < size; i++) {
                if (orders[i] == null && records.get(i).getRemark() != null
                        && records.get(i).getRemark().contains(order)) {
                    union(parent, i, entry.getValue());
                }
            }
        }
        // 同日同金额
        for (List<Integer> members : byDayAmount.values()) union(parent, members.get(0), members);

        Map<Integer, List<PxBookkeepingRecord>> clusters = new HashMap<>();
        for (int i = 0; i < size; i++) {
            clusters.computeIfAbsent(find(parent, i), key -> new ArrayList<>()).add(records.get(i));
        }
        for (List<PxBookkeepingRecord> cluster : clusters.values()) {
            if (cluster.size() < 2) continue;
            cluster.sort(Comparator.comparing(PxBookkeepingRecord::getPayTime,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(PxBookkeepingRecord::getId, Comparator.nullsLast(Comparator.naturalOrder())));
            groups.add(new Group(reason(cluster,zone), cluster));
        }
        groups.sort(Comparator.comparing((Group group) -> group.records().get(0).getPayTime(),
                Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(group -> group.records().get(0).getId(), Comparator.reverseOrder()));
        return groups;
    }

    private static String reason(List<PxBookkeepingRecord> cluster,ZoneId zone) {
        boolean order = false;
        boolean dayAmount = false;
        for (int i = 0; i < cluster.size() && !(order && dayAmount); i++) {
            for (int j = i + 1; j < cluster.size(); j++) {
                order |= sameOrder(cluster.get(i), cluster.get(j)) || sameOrder(cluster.get(j), cluster.get(i));
                dayAmount |= sameDayAndAmount(cluster.get(i), cluster.get(j),zone);
            }
        }
        if (order && dayAmount) return "同日同金额、同单号";
        return order ? "同单号" : "同日同金额";
    }

    /** a 标注的交易单号出现在 b 的备注里 */
    private static boolean sameOrder(PxBookkeepingRecord a, PxBookkeepingRecord b) {
        String order = orderNo(a.getRemark());
        return order != null && b.getRemark() != null && b.getRemark().contains(order);
    }

    private static boolean sameDayAndAmount(PxBookkeepingRecord a, PxBookkeepingRecord b) {
        return sameDayAndAmount(a,b,ZoneId.systemDefault());
    }
    private static boolean sameDayAndAmount(PxBookkeepingRecord a, PxBookkeepingRecord b,ZoneId zone) {
        if (a.getPayTime() == null || b.getPayTime() == null || a.getMoney() == null || b.getMoney() == null) {
            return false;
        }
        // 金额存为 DECIMAL(18,2)：按分相等，即相差不足 0.01 才算同金额
        return day(a.getPayTime(),zone).equals(day(b.getPayTime(),zone))
                && cents(a.getMoney()).equals(cents(b.getMoney()));
    }

    private static String day(Date time,ZoneId zone) {
        return time.toInstant().atZone(zone).toLocalDate().toString();
    }

    private static String cents(BigDecimal money) {
        return money.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static void union(int[] parent, int root, List<Integer> members) {
        for (Integer member : members) {
            int a = find(parent, root);
            int b = find(parent, member);
            if (a != b) parent[Math.max(a, b)] = Math.min(a, b);
        }
    }

    private static int find(int[] parent, int index) {
        while (parent[index] != index) {
            parent[index] = parent[parent[index]];
            index = parent[index];
        }
        return index;
    }

}
