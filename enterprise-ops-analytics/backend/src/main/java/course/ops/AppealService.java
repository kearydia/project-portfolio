package course.ops;

import course.ops.Appeals.*;
import course.ops.SessionAccess.Actor;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static course.ops.AuditMapper.Action.CREATE;
import static course.ops.AuditMapper.Action.UPDATE;
import static course.ops.AuditMapper.Resource.APPEAL;

@Service
class AppealService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private final AppealMapper appeals;
    private final OrderMapper orders;
    private final AuditService audit;

    AppealService(AppealMapper appeals, OrderMapper orders, AuditService audit) {
        this.appeals = appeals;
        this.orders = orders;
        this.audit = audit;
    }

    @Transactional(readOnly=true)
    public Page list(Actor actor, Filter query, Api.Paging paging) {
        Long employee = employeeScope(actor);
        Long department = departmentScope(actor);
        if (employee != null && query.employeeId() != null && !employee.equals(query.employeeId())) {
            throw Api.denied();
        }
        Filter filter = new Filter(query.status(), query.employeeId(), query.orderId());
        return new Page(appeals.list(filter, employee, department, paging.size(), paging.offset()),
                appeals.count(filter, employee, department), paging.page(), paging.size(),
                appeals.pending(employee, department));
    }

    /** 只能对本人经办的订单提出业绩质疑；同一订单同时只允许一条待处理申诉。 */
    @Transactional
    public Row create(Actor actor, Input input) {
        if (actor.employeeId() == null) {
            throw Api.denied();
        }
        Orders.Row order = Api.required(orders.one(input.orderId(), actor.employeeId(), null));
        if (!order.status().editable()) {
            throw Api.invalid("无效订单不能提出业绩申诉");
        }
        if (appeals.openFor(order.id(), actor.employeeId()) != 0) {
            throw Api.conflict("该订单已有待处理申诉，请等待处理结果");
        }
        appeals.insert(order.id(), actor.employeeId(), order.departmentId(), input.reason().strip(),
                input.expectedAmount());
        long id = appeals.insertedId();
        Row current = appeals.one(id);
        audit.record(actor, CREATE, APPEAL, id, null, current);
        return current;
    }

    @Transactional
    public Row withdraw(Actor actor, long id) {
        Row before = Api.required(appeals.one(id));
        if (actor.employeeId() == null || before.employeeId() != actor.employeeId()) {
            throw Api.denied();
        }
        if (before.status() != Status.OPEN) {
            throw Api.conflict("只有待处理的申诉可以撤回");
        }
        if (appeals.withdraw(id, before.version()) != 1) {
            throw Api.conflict("申诉已变化，请刷新后重试");
        }
        Row after = appeals.one(id);
        audit.record(actor, UPDATE, APPEAL, id, before, after);
        return after;
    }

    /** 负责人处理本部门申诉，老板处理全部；不能审批本人的申诉。 */
    @Transactional
    public Row decide(Actor actor, long id, Decision input) {
        if (!actor.canManage()) {
            throw Api.denied();
        }
        Api.required(appeals.lock(id));
        Row before = Api.required(appeals.one(id));
        if (actor.manager() && (actor.departmentId() == null || actor.departmentId() != before.departmentId())) {
            throw Api.denied();
        }
        if (actor.manager() && actor.employeeId() != null && actor.employeeId() == before.employeeId()) {
            throw Api.denied();
        }
        if (before.status() != Status.OPEN) {
            throw Api.conflict("该申诉已处理或已撤回");
        }
        if (input.status() == Status.OPEN || input.status() == Status.WITHDRAWN) {
            throw Api.invalid("处理结果只能是已通过或已驳回");
        }
        if (before.version() != input.expectedVersion()) {
            throw Api.conflict("申诉已变化，请刷新后重试");
        }
        if (appeals.decide(id, input.expectedVersion(), input.status(), actor.id(), input.note().strip(),
                LocalDateTime.now(BUSINESS_ZONE)) != 1) {
            throw Api.conflict("申诉已变化，请刷新后重试");
        }
        Row after = appeals.one(id);
        audit.record(actor, UPDATE, APPEAL, id, before, after);
        return after;
    }

    private Long employeeScope(Actor actor) {
        if (actor.owner() || actor.manager()) {
            return null;
        }
        if (actor.employeeId() == null) {
            throw Api.denied();
        }
        return actor.employeeId();
    }

    private Long departmentScope(Actor actor) {
        if (!actor.manager()) {
            return null;
        }
        if (actor.departmentId() == null) {
            throw Api.denied();
        }
        return actor.departmentId();
    }
}