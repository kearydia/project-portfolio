package course.ops;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 本机演示与答辩用的三级身份切换。默认关闭，只有显式开启 ops.demo.switch=true 时可用，
 * 关闭时所有接口按不存在处理（404）。普通登录仍走密码与 CSRF 流程。
 */
@RestController
@RequestMapping("/api/auth")
class DemoAccess {
    private final AccountMapper accounts;
    private final SessionAccess sessions;
    private final boolean enabled;

    DemoAccess(AccountMapper accounts, SessionAccess sessions,
               @Value("${ops.demo.switch:false}") boolean enabled) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.enabled = enabled;
    }

    @SessionAccess.Anonymous
    @GetMapping("/demo-accounts")
    Api.Reply list() {
        requireDemo();
        List<Accounts.View> rows = new ArrayList<>();
        for (Accounts.Row row : accounts.list(null, 200, 0)) {
            if (row.enabled()) {
                rows.add(row.view());
            }
        }
        rows.sort(Comparator.comparingInt(item -> rank(item.role())));
        return Api.Reply.ok(rows.stream().limit(12).toList());
    }

    @SessionAccess.Anonymous
    @PostMapping("/demo-switch")
    Api.Reply switchTo(@RequestBody Map<String, String> body, HttpServletRequest request) {
        requireDemo();
        String username = body.get("username");
        if (username == null || username.isBlank()) {
            throw Api.invalid("请选择演示身份");
        }
        Accounts.Row row = accounts.byUsername(username.strip());
        if (row == null || !row.enabled()) {
            throw new Api.Failure(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "该演示账号不可用");
        }
        return Api.Reply.ok(sessions.login(request, row));
    }

    private void requireDemo() {
        if (!enabled) {
            throw Api.missing();
        }
    }

    private int rank(Accounts.Role role) {
        return switch (role) {
            case OWNER -> 0;
            case MANAGER -> 1;
            case STAFF -> 2;
        };
    }
}