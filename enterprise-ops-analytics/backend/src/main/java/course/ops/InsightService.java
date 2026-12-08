package course.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import course.ops.Insights.Insight;
import course.ops.Insights.Report;
import course.ops.Orders.Filter;
import course.ops.Orders.Rank;
import course.ops.Orders.Totals;
import course.ops.SessionAccess.Actor;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 内置 AI 分析系统：本地统计引擎负责绝大部分指标计算（月度环比、客户集中度、
 * 状态分布、平台贡献、风险预警）；设置 ARK_API_KEY 环境变量后额外调用豆包
 * （火山方舟）大模型生成总体研判，任何失败都自动降级为纯本地结论。
 */
@Service
class InsightService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MOOM_WARN_LINE = BigDecimal.valueOf(-30);
    private static final BigDecimal CONCENTRATION_WARN_LINE = BigDecimal.valueOf(50);
    private final OrderMapper orders;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    InsightService(OrderMapper orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public Report analyze(Actor actor, Filter query) {
        Window window = window(actor, query);
        Totals effective = orders.effective(window.filter());
        List<OrderMapper.MonthRow> monthRows = orders.months(window.filter());
        List<Rank> customers = orders.customers(window.filter());
        List<OrderMapper.StatusRow> statuses = orders.statusCounts(window.filter());
        List<OrderMapper.Contribution> platforms = orders.platforms(window.filter());

        Map<String,Object> metrics = new LinkedHashMap<>();
        List<Insight> insights = new ArrayList<>();
        localAnalysis(metrics, insights, effective, monthRows, customers, statuses, platforms);

        String engine = "local";
        String advice = askModel(prompt(metrics));
        if (advice != null && !advice.isBlank()) {
            engine = "doubao";
            insights.add(0, new Insight("ai", "AI 总体研判", advice.strip()));
        }
        return new Report(engine, window.label(), metrics, insights);
    }

    /** 本地统计引擎：不依赖任何外部服务即可计算绝大部分分析指标。 */
    private void localAnalysis(Map<String,Object> metrics, List<Insight> insights, Totals effective,
                               List<OrderMapper.MonthRow> monthRows, List<Rank> customers,
                               List<OrderMapper.StatusRow> statuses, List<OrderMapper.Contribution> platforms) {
        metrics.put("effectiveAmount", effective.amount());
        metrics.put("effectiveCount", effective.count());
        metrics.put("averageOrderAmount", average(effective.amount(), effective.count()));
        if (effective.count() == 0) {
            insights.add(new Insight("info", "暂无有效订单",
                    "统计范围内没有已完成订单。可调整时间范围，或先在「销售订单」中录入/导入订单。"));
            return;
        }

        monthTrend(metrics, insights, monthRows);
        concentration(metrics, insights, customers, effective.amount());
        statusMix(metrics, insights, statuses);
        platformMix(metrics, insights, platforms, effective.amount());
    }

    private void monthTrend(Map<String,Object> metrics, List<Insight> insights,
                            List<OrderMapper.MonthRow> monthRows) {
        if (monthRows.isEmpty()) {
            return;
        }
        OrderMapper.MonthRow latest = monthRows.get(monthRows.size() - 1);
        metrics.put("latestMonth", latest.month());
        metrics.put("latestMonthAmount", latest.amount());
        if (monthRows.size() < 2) {
            insights.add(new Insight("info", "月度走势",
                    latest.month() + " 录得有效销售额 " + latest.amount() + " 元，暂无上月数据可作环比。"));
            return;
        }
        OrderMapper.MonthRow previous = monthRows.get(monthRows.size() - 2);
        if (previous.amount().signum() <= 0) {
            return;
        }
        BigDecimal growth = percent(latest.amount().subtract(previous.amount()), previous.amount());
        metrics.put("latestMonthGrowthPercent", growth);
        if (growth.compareTo(MOOM_WARN_LINE) <= 0) {
            insights.add(new Insight("warn", "销售额环比下滑（预警）",
                    latest.month() + " 有效销售额 " + latest.amount() + " 元，较 " + previous.month()
                            + " 下降 " + growth.abs() + "%，已超过 30% 预警线，建议核查客户流失与在途订单。"));
        } else if (growth.signum() > 0) {
            insights.add(new Insight("good", "销售额环比增长",
                    latest.month() + " 有效销售额 " + latest.amount() + " 元，较 " + previous.month()
                            + " 增长 " + growth + "%，势头良好，可总结本月打法。"));
        } else {
            insights.add(new Insight("info", "销售额环比持平",
                    latest.month() + " 与 " + previous.month() + " 有效销售额基本持平（" + latest.amount() + " 元）。"));
        }
    }

    private void concentration(Map<String,Object> metrics, List<Insight> insights,
                               List<Rank> customers, BigDecimal total) {
        if (customers.isEmpty() || total.signum() <= 0) {
            return;
        }
        Rank top = customers.get(0);
        BigDecimal share = percent(top.amount(), total);
        metrics.put("topCustomer", top.name());
        metrics.put("topCustomerAmount", top.amount());
        metrics.put("topCustomerSharePercent", share);
        if (share.compareTo(CONCENTRATION_WARN_LINE) > 0) {
            insights.add(new Insight("warn", "客户集中度偏高（预警）",
                    "客户「" + top.name() + "」贡献 " + share + "% 的有效销售额（" + top.amount()
                            + " 元），单一客户依赖风险较大，建议主动拓展新客户。"));
        } else {
            insights.add(new Insight("info", "头部客户",
                    "客户「" + top.name() + "」以 " + top.amount() + " 元位居第一，占有效销售额 " + share + "%。"));
        }
    }

    private void statusMix(Map<String,Object> metrics, List<Insight> insights,
                           List<OrderMapper.StatusRow> statuses) {
        long pending = 0, returning = 0, voided = 0;
        BigDecimal pendingAmount = BigDecimal.ZERO, returningAmount = BigDecimal.ZERO, voidAmount = BigDecimal.ZERO;
        for (OrderMapper.StatusRow row : statuses) {
            switch (row.status()) {
                case PENDING -> { pending = row.count(); pendingAmount = row.amount(); }
                case RETURNING -> { returning = row.count(); returningAmount = row.amount(); }
                case VOID -> { voided = row.count(); voidAmount = row.amount(); }
                default -> { }
            }
        }
        metrics.put("pendingCount", pending);
        metrics.put("pendingAmount", pendingAmount);
        metrics.put("returningCount", returning);
        metrics.put("returningAmount", returningAmount);
        metrics.put("voidCount", voided);
        metrics.put("voidAmount", voidAmount);
        if (pending + returning > 0) {
            insights.add(new Insight("warn", "在途订单提醒",
                    "范围内还有未完成订单 " + pending + " 笔（" + pendingAmount + " 元）、待返回订单 " + returning
                            + " 笔（" + returningAmount + " 元），均不计入业绩，请及时跟进处理。"));
        } else {
            insights.add(new Insight("good", "订单状态健康",
                    "范围内没有未完成、待返回订单，全部订单均已结清或正常关闭。"));
        }
        if (voided > 0) {
            insights.add(new Insight("info", "无效订单说明",
                    "范围内有 " + voided + " 笔无效订单（" + voidAmount + " 元），已排除在业绩统计之外。"));
        }
    }

    private void platformMix(Map<String,Object> metrics, List<Insight> insights,
                             List<OrderMapper.Contribution> platforms, BigDecimal total) {
        if (platforms.isEmpty() || total.signum() <= 0) {
            return;
        }
        OrderMapper.Contribution top = platforms.get(0);
        BigDecimal share = percent(top.amount(), total);
        metrics.put("topPlatform", top.name());
        metrics.put("topPlatformAmount", top.amount());
        metrics.put("topPlatformSharePercent", share);
        insights.add(new Insight("info", "平台贡献",
                "「" + top.name() + "」是第一大销售渠道，贡献有效销售额 " + share + "%（" + top.amount()
                        + " 元，" + top.count() + " 笔）。"));
    }

    private Window window(Actor actor, Filter query) {
        if (query.dateFrom() != null && query.dateTo() != null && query.dateFrom().isAfter(query.dateTo())) {
            throw Api.invalid("开始日期不能晚于结束日期");
        }
        YearMonth current = YearMonth.now(BUSINESS_ZONE);
        LocalDate start = query.dateFrom() == null ? current.minusMonths(5).atDay(1) : query.dateFrom();
        LocalDate end = query.dateTo() == null ? current.atEndOfMonth() : query.dateTo();
        if (ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end)) > 119) {
            throw Api.invalid("AI 分析最多支持 120 个月的数据");
        }
        Long employee = null;
        Long department = null;
        if (actor.staff()) {
            if (actor.employeeId() == null) {
                throw Api.denied();
            }
            employee = actor.employeeId();
            if (query.employeeId() != null && !query.employeeId().equals(employee)) {
                throw Api.denied();
            }
        } else if (actor.manager()) {
            if (actor.departmentId() == null) {
                throw Api.denied();
            }
            department = actor.departmentId();
        } else {
            department = query.departmentId();
        }
        Filter filter = new Filter(start, end, department, Api.search(query.customerName()), null,
                employee == null ? query.employeeId() : employee, null, query.platformId());
        return new Window(filter, start + " ~ " + end);
    }

    private String prompt(Map<String,Object> metrics) {
        StringBuilder text = new StringBuilder("以下是某企业销售统计指标（统计口径：仅已完成订单计入业绩）：\n");
        metrics.forEach((key, value) -> text.append(key).append('=').append(value).append('\n'));
        return text.toString();
    }

    /**
     * 调用豆包大模型生成总体研判。未配置 ARK_API_KEY 时返回 null（纯本地模式）；
     * 网络失败、超时或响应异常时同样返回 null，自动降级为本地分析。
     */
    String askModel(String userPrompt) {
        String key = System.getenv("ARK_API_KEY");
        if (key == null || key.isBlank()) {
            return null;
        }
        String model = env("ARK_MODEL", "doubao-pro-32k");
        String url = env("ARK_BASE_URL", "https://ark.cn-beijing.volces.com/api/v3/chat/completions");
        try {
            ObjectNode body = json.createObjectNode();
            body.put("model", model);
            body.put("temperature", 0.3);
            body.put("max_tokens", 800);
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content",
                    "你是企业销售运营分析助手。请基于用户给出的统计指标，用简体中文输出三部分："
                            + "1.总体表现；2.主要风险；3.行动建议。全文 300 字以内，只使用给定数据，不要编造。");
            messages.addObject().put("role", "user").put("content", userPrompt);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                return null;
            }
            JsonNode content = json.readTree(response.body()).path("choices").path(0).path("message").path("content");
            return content.isMissingNode() || content.isNull() ? null : content.asText();
        } catch (Exception failure) {
            return null;
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal average(BigDecimal total, long count) {
        return count == 0 ? null : total.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
    }

    private record Window(Filter filter, String label) {}
}
