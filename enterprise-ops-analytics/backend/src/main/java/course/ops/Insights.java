package course.ops;

import java.util.List;
import java.util.Map;

/** AI 分析结果契约：engine=local 表示本地统计引擎，doubao 表示豆包大模型增强。 */
final class Insights {
    private Insights() {}

    /** level：info 常规 / good 好消息 / warn 预警 / ai 大模型总体研判。 */
    record Insight(String level, String title, String detail) {}

    record Report(String engine, String range, Map<String,Object> metrics, List<Insight> insights) {}
}
