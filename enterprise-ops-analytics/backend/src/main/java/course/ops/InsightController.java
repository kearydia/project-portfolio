package course.ops;

import course.ops.Orders.Filter;
import course.ops.SessionAccess.Actor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class InsightController {
    private final InsightService service;

    InsightController(InsightService service) {
        this.service = service;
    }

    /** 内置 AI 分析：本地统计引擎随时可用，配置 ARK_API_KEY 后叠加豆包研判；数据范围随角色自动收敛。 */
    @GetMapping("/ai/insights")
    Api.Reply insights(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @ModelAttribute Filter filter) {
        return Api.Reply.ok(service.analyze(actor, filter));
    }
}
