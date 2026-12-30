package edu.neu.portfolio.market;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Random;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile(MarketDemo.PROFILE)
class MarketDemo {
    private record Fund(String code, String name, String category) {}
    private static final List<Fund> FUNDS = List.of(
            new Fund("010201", "远山宽基指数", "权益类"),
            new Fund("010202", "星河红利指数", "权益类"),
            new Fund("010203", "澄海利率债指数", "债券类"),
            new Fund("010204", "云帆短债", "债券类"),
            new Fund("010205", "朝露货币", "货币类"));

    private final JdbcTemplate jdbc;

    MarketDemo(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // 先由 DemoAccounts 创建账号。只为新建的示例产品写入数据，重启不覆盖已有配置。
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seed() {
        for (var sample : SAMPLES) product(sample);
        repairBenchmarks();
    }

    static final String PROFILE = "demo & !integration";
    static final String SOURCE = "实训模拟净值与基准，非实盘数据";
    private record Sample(int number, String name, int risk, String type, String strategy, List<Integer> weights) {
        String id() { return number == 8 ? "draft" : "p" + number; }
    }
    private static final List<Sample> SAMPLES = List.of(
            new Sample(1, "远山均衡优选", 3, "股债均衡", "以宽基指数和利率债为核心，每季度按目标比例再平衡。", List.of(25,15,30,15,10)),
            new Sample(2, "清泉短债组合", 2, "稳健固收", "配置利率债与短债基金，保留部分货币类资产。", List.of(0,0,50,20,25)),
            new Sample(3, "星河成长精选", 4, "权益增强", "以权益指数为主，搭配少量债券基金。", List.of(45,25,15,5,5)),
            new Sample(4, "朝露现金管理", 1, "现金管理", "以货币基金为主，保留现金用于日常流动性管理。", List.of(0,0,0,0,90)),
            new Sample(5, "长风红利配置", 3, "红利策略", "侧重红利指数，结合债券与现金分散单一风格风险。", List.of(10,35,25,15,10)),
            new Sample(6, "云帆权益进取", 5, "权益成长", "集中配置权益指数，净值波动较大。", List.of(60,30,0,0,5)),
            new Sample(7, "远山稳健新选", 2, "稳健固收", "以债券基金为主，少量配置指数基金。", List.of(5,5,45,15,20)),
            new Sample(8, "未上架样例", 2, "稳健固收", "仅用于未发布场景验收。", List.of(0,0,50,20,25)));

    // 独立演示的批准快照与初始化共用同一份只读定义，不能用待校验的表反推。
    static Map<String, BigDecimal> snapshot(String id, int version) {
        if (version != 2) return Map.of();
        var result = new HashMap<String, BigDecimal>();
        for (var sample : SAMPLES) {
            if (!sample.id().equals(id)) continue;
            for (int i = 0; i < FUNDS.size(); i++) {
                int weight = sample.weights().get(i);
                if (weight > 0) result.put(FUNDS.get(i).code(), BigDecimal.valueOf(weight));
            }
        }
        return result;
    }

    private void product(Sample sample) {
        int n = sample.number(), risk = sample.risk();
        String id = sample.id(), name = sample.name(), type = sample.type(), strategy = sample.strategy();
        var weights = sample.weights();
        if (jdbc.queryForObject("SELECT COUNT(*) FROM market_product WHERE id = ?", Integer.class, id) > 0) return;
        LocalDate start = LocalDate.parse(n == 7 ? "2026-12-18" : "2025-01-02");
        int cash = 100 - weights.stream().mapToInt(Integer::intValue).sum();
        jdbc.update("""
                INSERT INTO market_product
                (id,code,name,product_type,risk,version,synced_version,status,materials_ready,sale_open,
                 listed_at,effective_at,cash,minimum,daily_limit,strategy,feature,manager,hours,fee,warning,
                 source_label,benchmark_name)
                VALUES (?,?,?,?,?,2,2,?,TRUE,TRUE,?,?,?,?,100000,?,?,
                 '林澈 · 多资产配置研究员，负责基金筛选与再平衡。',
                 '交易日 15:00 前受理，截止后顺延至下一交易日。','按资产净值收取投顾服务费，年费率 0.30%。',
                 '净值随市场波动，可能发生本金损失。历史表现不代表未来收益。',
                 ?,?)
                """, id, String.valueOf(100216 + n), name, type, "R" + risk, n == 8 ? "DRAFT" : "LISTED",
                start, start, cash, n == 1 ? 10000 : 1000, strategy, type + "型组合，每季度检查配置偏离程度。", SOURCE, BENCHMARK_NAME);
        for (int i = 0; i < weights.size(); i++) {
            var fund = FUNDS.get(i);
            if (weights.get(i) > 0) jdbc.update("""
                    INSERT INTO market_target (product_id,version,code,name,category,weight)
                    VALUES (?,2,?,?,?,?)
                    """, id, fund.code(), fund.name(), fund.category(), weights.get(i));
        }
        if (n < 7) history(id, start, risk, n);
        if (n == 1) report();
    }

    private void report() {
        int count = jdbc.update("""
                INSERT INTO market_report
                (id,product_id,customer_id,valued_at,cash,agreement_active,disclosure_allowed,released_at)
                SELECT 'demo-q3','p1',id,'2026-09-30',6,TRUE,TRUE,'2026-10-08 00:00:00'
                FROM app_user WHERE username='customer1'
                """);
        if (count == 0) return;
        var weights = List.of("26.30","14.20","29.00","15.50","9.00");
        for (int i = 0; i < FUNDS.size(); i++) {
            var fund = FUNDS.get(i);
            jdbc.update("""
                    INSERT INTO market_position (report_id,code,name,weight) VALUES ('demo-q3',?,?,?)
                    """, fund.code(), fund.name(), new BigDecimal(weights.get(i)));
        }
    }

    private void history(String id, LocalDate start, int risk, int seed) {
        var random = new Random(seed);
        var batch = new ArrayList<Object[]>();
        var nav = BigDecimal.ONE;
        for (var day : BENCHMARK.keySet()) {
            if (day.isBefore(start)) continue;
            if (!day.equals(start)) {
                double market = random.nextDouble() - 0.5;
                nav = next(nav, risk * (0.00012 + (market * 0.55 + random.nextDouble() - 0.5) * 0.0035));
            }
            batch.add(new Object[]{id, day, nav, BENCHMARK.get(day)});
        }
        jdbc.batchUpdate("""
                INSERT INTO market_valuation (product_id,segment,valued_at,nav,benchmark) VALUES (?,1,?,?,?)
                """, batch);
    }

    private static final String BENCHMARK_NAME = "沪深 300";
    private static final Map<LocalDate, BigDecimal> BENCHMARK = calendar("CSI300");

    private static Map<LocalDate, BigDecimal> calendar(String index) {
        var result = new LinkedHashMap<LocalDate, BigDecimal>();
        var random = new Random(index.hashCode());
        var level = BigDecimal.ONE;
        var end = LocalDate.of(2026, 12, 18);
        for (var day = LocalDate.of(2025, 1, 2); !day.isAfter(end); day = day.plusDays(1)) {
            if (day.getDayOfWeek().getValue() > 5) continue;
            if (!result.isEmpty()) level = next(level, 0.0001 + (random.nextDouble() - 0.5) * 0.014);
            result.put(day, level);
        }
        return result;
    }

    // 只修复旧演示库中已标记的首段模拟基准，保留空值、产品净值和其他来源。
    private void repairBenchmarks() {
        var changes = new ArrayList<Object[]>();
        jdbc.query("""
                SELECT v.product_id,v.valued_at,v.benchmark
                FROM market_valuation v JOIN market_product p ON p.id=v.product_id
                WHERE p.source_label=? AND p.benchmark_name=? AND v.segment=1 AND v.benchmark IS NOT NULL
                  AND p.id IN ('p1','p2','p3','p4','p5','p6') AND p.code=100216+SUBSTRING(p.id,2)
                """, rs -> {
            var day = rs.getObject("valued_at", LocalDate.class);
            var expected = BENCHMARK.get(day);
            if (expected != null && expected.compareTo(rs.getBigDecimal("benchmark")) != 0) {
                changes.add(new Object[]{expected, rs.getString("product_id"), day, SOURCE, BENCHMARK_NAME});
            }
        }, SOURCE, BENCHMARK_NAME);
        if (!changes.isEmpty()) jdbc.batchUpdate("""
                UPDATE market_valuation v JOIN market_product p ON p.id=v.product_id
                SET v.benchmark=? WHERE v.product_id=? AND v.segment=1 AND v.valued_at=?
                  AND p.source_label=? AND p.benchmark_name=? AND v.benchmark IS NOT NULL
                """, changes);
    }

    private static BigDecimal next(BigDecimal value, double rate) {
        return value.multiply(BigDecimal.ONE.add(BigDecimal.valueOf(rate))).setScale(12, RoundingMode.HALF_UP);
    }
}
