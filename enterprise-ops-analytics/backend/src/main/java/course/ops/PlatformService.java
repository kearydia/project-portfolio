package course.ops;

import course.ops.Accounts.Role;
import course.ops.Api.Paging;
import course.ops.AuditMapper.Action;
import course.ops.AuditMapper.Resource;
import course.ops.Catalog.Employee;
import course.ops.Catalog.Employment;
import course.ops.Catalog.Product;
import course.ops.Platforms.*;
import course.ops.SessionAccess.Actor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PlatformService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private final PlatformMapper platforms;
    private final CatalogMapper catalog;
    private final OrderMapper orders;
    private final AuditService audit;
    private final OrderService orderService;
    private final SecureRandom random = new SecureRandom();

    PlatformService(PlatformMapper platforms, CatalogMapper catalog, OrderMapper orders, AuditService audit,
                    OrderService orderService) {
        this.platforms = platforms;
        this.catalog = catalog;
        this.orders = orders;
        this.audit = audit;
        this.orderService = orderService;
    }

    @Transactional(readOnly=true)
    public Api.Reply list(String q, Paging page) {
        String search = Api.search(q);
        return page.result(platforms.list(search, page.size(), page.offset()), platforms.count(search));
    }

    @Transactional(readOnly=true)
    public List<Option> options() {
        return platforms.options();
    }

    @Transactional
    public Platform create(Actor actor, Input input) {
        requireUnique(input.code().strip(), 0);
        platforms.insert(input.code().strip(), input.name().strip(), input.kind(), contact(input),
                input.enabled(), null, null, null);
        Platform current = platforms.byId(platforms.insertedId());
        audit.record(actor, Action.CREATE, Resource.PLATFORM, current.id(), null, current);
        return current;
    }

    @Transactional
    public Platform update(Actor actor, long id, Input input) {
        Platform before = Api.required(platforms.byId(id));
        requireUnique(input.code().strip(), id);
        platforms.update(id, input.code().strip(), input.name().strip(), input.kind(), contact(input), input.enabled());
        Platform current = platforms.byId(id);
        audit.record(actor, Action.UPDATE, Resource.PLATFORM, id, before, current);
        return current;
    }

    @Transactional
    public void delete(Actor actor, long id) {
        Platform before = Api.required(platforms.byId(id));
        platforms.delete(id);
        audit.record(actor, Action.DELETE, Resource.PLATFORM, id, before, null);
    }

    /** 重新生成对接令牌，明文只在此次响应中返回一次。 */
    @Transactional
    public Token issueToken(Actor actor, long id) {
        Platform before = Api.required(platforms.byId(id));
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        String hint = token.substring(token.length() - 6);
        LocalDateTime issuedAt = LocalDateTime.now(BUSINESS_ZONE);
        platforms.setToken(id, sha256(token), hint, issuedAt);
        audit.record(actor, Action.UPDATE, Resource.PLATFORM, id, before, Map.of("tokenHint", hint, "issuedAt", issuedAt));
        return new Token(token, hint, issuedAt);
    }

    /** 平台侧推送订单：令牌即身份，按平台单号幂等，重复推送返回原订单。 */
    @Transactional
    public Map<String,Object> inbound(String token, Inbound input) {
        Platform platform = token == null || token.isBlank() ? null : platforms.byToken(sha256(token.strip()));
        if (platform == null) {
            throw new Api.Failure(HttpStatus.UNAUTHORIZED, "PLATFORM_TOKEN_INVALID", "对接令牌无效或平台已停用");
        }
        Long existing = orders.byExternal(platform.id(), input.externalOrderNo().strip());
        if (existing != null) {
            return Map.of("orderId", existing, "duplicated", true);
        }
        Employee employee = catalog.employeeByNo(input.employeeNo().strip());
        if (employee == null || employee.status() != Employment.ACTIVE) {
            throw Api.invalid("平台业务员工号不存在或已离职");
        }
        long customerId = resolveCustomer(platform, employee, input.customerName());
        List<Orders.InputLine> items = new ArrayList<>();
        for (InboundLine line : input.items()) {
            Product product = catalog.productBySku(line.sku().strip());
            if (product == null || !product.enabled()) {
                throw Api.invalid("商品SKU不存在或已停售：" + line.sku().strip());
            }
            items.add(new Orders.InputLine(null, product.id(), line.quantity()));
        }
        Orders.Status status = input.status() == null ? Orders.Status.COMPLETED : input.status();
        if (status == Orders.Status.VOID) {
            throw Api.invalid("平台推送不能直接创建无效订单");
        }
        String username = ("platform:" + platform.code());
        Actor actor = new Actor(0, username.length() > 40 ? username.substring(0, 40) : username,
                Role.OWNER, employee.id(), employee.departmentId());
        Orders.Create create = new Orders.Create(input.businessDate(), customerId, employee.id(),
                platform.id(), status, items);
        Orders.Detail created = orderService.create(actor, create);
        platforms.touchSync(platform.id(), LocalDateTime.now(BUSINESS_ZONE));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("orderId", created.order().id());
        result.put("orderNo", created.order().orderNo());
        result.put("status", created.order().status());
        result.put("duplicated", false);
        return result;
    }

    private long resolveCustomer(Platform platform, Employee employee, String name) {
        String customerName = name == null || name.isBlank() ? "平台客户-" + platform.code() : name.strip();
        var existing = catalog.customerByName(customerName, employee.id());
        if (existing != null) {
            return existing.id();
        }
        catalog.insertCustomer(customerName, employee.id(), true);
        return catalog.insertedId();
    }

    private void requireUnique(String code, long id) {
        if (platforms.codeTaken(code, id) != 0) {
            throw Api.invalid("平台编码已存在，请更换");
        }
    }

    private String contact(Input input) {
        return input.contact() == null || input.contact().isBlank() ? null : input.contact().strip();
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            var text = new StringBuilder(64);
            for (byte item : digest) {
                text.append(String.format("%02x", item));
            }
            return text.toString();
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("缺少 SHA-256 支持", failure);
        }
    }
}