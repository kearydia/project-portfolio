package course.ops;

import course.ops.Accounts.Role;
import course.ops.Insights.Insight;
import course.ops.Insights.Report;
import course.ops.Orders.Filter;
import course.ops.Orders.Rank;
import course.ops.Orders.Status;
import course.ops.Orders.Totals;
import course.ops.SessionAccess.Actor;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InsightTest {
    private static final Actor STAFF = new Actor(2, "sandbox_east", Role.STAFF, 21L, 1L);
    private static final Actor OWNER = new Actor(1, "sandbox_admin", Role.OWNER, null, null);
    private static final Filter DEFAULTS = new Filter(null, null, null, null, null, null, null, null);

    private final OrderMapper orders = mock(OrderMapper.class);

    private void stubBusinessData() {
        when(orders.effective(any())).thenReturn(new Totals(10, new BigDecimal("100000.00")));
        when(orders.months(any())).thenReturn(List.of(
                new OrderMapper.MonthRow("2026-10", 4, new BigDecimal("80000.00")),
                new OrderMapper.MonthRow("2026-11", 6, new BigDecimal("20000.00"))));
        when(orders.customers(any())).thenReturn(List.of(
                new Rank(1, "大客户甲", 5, new BigDecimal("60000.00")),
                new Rank(2, "客户乙", 5, new BigDecimal("40000.00"))));
        when(orders.statusCounts(any())).thenReturn(List.of(
                new OrderMapper.StatusRow(Status.COMPLETED, 10, new BigDecimal("100000.00")),
                new OrderMapper.StatusRow(Status.PENDING, 2, new BigDecimal("5000.00")),
                new OrderMapper.StatusRow(Status.RETURNING, 1, new BigDecimal("3000.00")),
                new OrderMapper.StatusRow(Status.VOID, 1, new BigDecimal("999.00"))));
        when(orders.platforms(any())).thenReturn(List.of(
                new OrderMapper.Contribution("抖音小店", 7, new BigDecimal("70000.00")),
                new OrderMapper.Contribution("线下自营", 3, new BigDecimal("30000.00"))));
    }

    @Test
    void localEngineComputesRisksAndMetricsWithoutExternalService() {
        stubBusinessData();
        InsightService local = new InsightService(orders) {
            @Override
            String askModel(String userPrompt) {
                return null;
            }
        };
        Report report = local.analyze(OWNER, DEFAULTS);
        assertThat(report.engine()).isEqualTo("local");
        assertThat(report.range()).isNotBlank();
        assertThat(report.metrics())
                .containsEntry("effectiveCount", 10L)
                .containsEntry("averageOrderAmount", new BigDecimal("10000.00"))
                .containsEntry("latestMonthGrowthPercent", new BigDecimal("-75.00"))
                .containsEntry("topCustomerSharePercent", new BigDecimal("60.00"))
                .containsEntry("topPlatform", "抖音小店");
        assertThat(report.insights()).extracting(Insight::title)
                .contains("销售额环比下滑（预警）", "客户集中度偏高（预警）", "在途订单提醒", "无效订单说明", "平台贡献");
        assertThat(report.insights()).noneMatch(insight -> insight.level().equals("ai"));
    }

    @Test
    void emptyRangeProducesGuidanceInsteadOfNumbers() {
        when(orders.effective(any())).thenReturn(new Totals(0, new BigDecimal("0.00")));
        InsightService local = new InsightService(orders) {
            @Override
            String askModel(String userPrompt) {
                return null;
            }
        };
        Report report = local.analyze(OWNER, DEFAULTS);
        assertThat(report.engine()).isEqualTo("local");
        assertThat(report.insights()).singleElement()
                .satisfies(insight -> assertThat(insight.title()).contains("暂无有效订单"));
    }

    @Test
    void doubaoAnswerBecomesAiInsightWhileLocalInsightsSurvive() {
        stubBusinessData();
        InsightService enhanced = new InsightService(orders) {
            @Override
            String askModel(String userPrompt) {
                assertThat(userPrompt).contains("effectiveCount=10");
                return " 总体承压，建议优先跟进在途订单。 ";
            }
        };
        Report report = enhanced.analyze(OWNER, DEFAULTS);
        assertThat(report.engine()).isEqualTo("doubao");
        assertThat(report.insights()).first()
                .satisfies(insight -> {
                    assertThat(insight.level()).isEqualTo("ai");
                    assertThat(insight.detail()).isEqualTo("总体承压，建议优先跟进在途订单。");
                });
        assertThat(report.insights()).extracting(Insight::level).contains("warn");
    }

    @Test
    void staffSeesOnlyOwnDataAndCannotProbeOtherEmployees() {
        when(orders.effective(any())).thenReturn(new Totals(0, new BigDecimal("0.00")));
        InsightService local = new InsightService(orders) {
            @Override
            String askModel(String userPrompt) {
                return null;
            }
        };
        assertThatThrownBy(() -> local.analyze(STAFF,
                new Filter(null, null, null, null, null, 99L, null, null)))
                .isInstanceOf(Api.Failure.class).hasMessageContaining("权限");
        local.analyze(STAFF, DEFAULTS);
        var filter = org.mockito.ArgumentCaptor.forClass(Filter.class);
        verify(orders).effective(filter.capture());
        assertThat(filter.getValue().employeeId()).isEqualTo(21);
        assertThat(filter.getValue().departmentId()).isNull();
        assertThat(filter.getValue().status()).isNull();
    }

    @Test
    void arkCallIsSkippedWhenKeyIsNotConfigured() {
        assumeThat(System.getenv("ARK_API_KEY")).isNullOrEmpty();
        assertThat(new InsightService(orders).askModel("测试指标")).isNull();
    }
}
