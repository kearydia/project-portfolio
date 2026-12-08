package course.ops;

import course.ops.Platforms.Inbound;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/**
 * 对外销售平台对接入口。平台用「对接令牌」证明身份，不走浏览器会话，也不需要 CSRF。
 * 令牌由老板在「销售平台」页面生成，只显示一次；重复推送同一平台单号不会重复建单。
 */
@RestController
@RequestMapping("/api/integration")
class IntegrationController {
    private final PlatformService service;

    IntegrationController(PlatformService service) {
        this.service = service;
    }

    @SessionAccess.TokenApi
    @PostMapping("/orders")
    Api.Reply push(@RequestHeader(value="X-Platform-Token",required=false) String token,
                   @RequestBody @Valid Inbound input) {
        return Api.Reply.ok(service.inbound(token, input));
    }
}