package course.ops;

import course.ops.Orders.*;
import course.ops.Orders.Month;
import course.ops.SessionAccess.Actor;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static course.ops.AuditMapper.Action.*;
import static course.ops.AuditMapper.Resource.ORDER;

@Service
class OrderService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final int EXPORT_ORDERS = 5000;
    private static final int EXPORT_LINES = 50000;
    private static final int IMPORT_ORDERS = 200;
    private final OrderMapper orders;
    private final CatalogMapper catalog;
    private final PlatformMapper platforms;
    private final AuditService audit;

    OrderService(OrderMapper orders, CatalogMapper catalog, PlatformMapper platforms, AuditService audit) {
        this.orders = orders;
        this.catalog = catalog;
        this.platforms = platforms;
        this.audit = audit;
    }

    @Transactional(readOnly=true)
    public Page list(Actor actor, Filter query, Api.Paging page) {
        Filter filter = scoped(actor, query);
        Totals totals = orders.effective(filter);
        return new Page(orders.list(filter, page.size(), page.offset()), orders.count(filter),
                page.page(), page.size(), totals.amount(), totals.count());
    }

    @Transactional(readOnly=true)
    public Detail detail(Actor actor, long id) {
        return read(id, employeeScope(actor), departmentScope(actor));
    }

    @Transactional
    public Detail create(Actor actor, Create input) {
        LocalDate date = date(input.businessDate());
        long employeeId;
        if (actor.owner()) {
            employeeId = requireEmployee(input.employeeId());
        } else if (actor.manager()) {
            employeeId = input.employeeId() == null ? requireActorEmployee(actor) : input.employeeId();
        } else {
            employeeId = requireActorEmployee(actor);
            if (input.employeeId() != null && input.employeeId() != employeeId) {
                throw Api.denied();
            }
        }
        var employee = catalog.employee(employeeId, true);
        if (employee == null || employee.status() != Catalog.Employment.ACTIVE) {
            throw Api.invalid("请选择在职经办人");
        }
        if (actor.manager() && (actor.departmentId() == null || employee.departmentId() != actor.departmentId())) {
            throw Api.denied();
        }
        Status status = input.status() == null ? Status.COMPLETED : input.status();
        if (status == Status.VOID) {
            throw Api.invalid("新建订单不能直接标记为无效，请先创建再作废");
        }
        Long platformId = platform(input.platformId());
        validateCustomer(input.customerId(), employeeScope(actor));
        List<Line> lines = priceLines(input.items(), Map.of());
        String number = "SO-" + UUID.randomUUID().toString().replace("-", "");
        orders.insert(number, date, input.customerId(), employeeId, employee.departmentId(), platformId, null,
                status, total(lines));
        long orderId = orders.insertedId();
        for (Line line : lines) {
            orders.addLine(orderId, line);
        }
        Detail after = read(orderId, employeeScope(actor), departmentScope(actor));
        audit.record(actor, CREATE, ORDER, orderId, null, after);
        return after;
    }

    @Transactional
    public Detail update(Actor actor, long id, Update input) {
        Api.required(orders.lock(id));
        Detail before = read(id, null, null);
        requireManage(actor, before.order().departmentId());
        if (!before.order().status().editable()) {
            throw Api.conflict("无效订单不能修改，请先恢复订单状态");
        }
        checkVersion(before.order(), input.expectedVersion());
        validateCustomer(input.customerId(), null);
        Long platformId = platform(input.platformId());
        Map<Long, Line> original = before.items().stream().collect(Collectors.toMap(Line::lineId, Function.identity()));
        List<Line> lines = priceLines(input.items(), original);
        if (orders.update(id, input.expectedVersion(), date(input.businessDate()), input.customerId(), platformId,
                total(lines)) != 1) {
            throw Api.conflict("订单已变化，请刷新后重试");
        }
        for (Line line : lines) {
            if (line.lineId() == 0) {
                orders.addLine(id, line);
            } else {
                orders.updateLine(id, line);
                original.remove(line.lineId());
            }
        }
        for (Long removed : original.keySet()) {
            orders.deleteLine(id, removed);
        }
        Detail after = read(id, null, null);
        audit.record(actor, UPDATE, ORDER, id, before, after);
        return after;
    }

    /**
     * 订单状态流转：已完成 / 未完成 / 待返回 / 无效。
     * 只有已完成计入业绩；作废时记录操作人与时间，恢复时清空；无效订单只能恢复为已完成。
     */
    @Transactional
    public Detail changeStatus(Actor actor, long id, long version, String reason, Status next) {
        Api.required(orders.lock(id));
        Detail before = read(id, null, null);
        requireManage(actor, before.order().departmentId());
        checkVersion(before.order(), version);
        Status previous = before.order().status();
        if (previous == next) {
            throw Api.invalid("订单已是「" + next.label() + "」状态");
        }
        if (previous == Status.VOID && next != Status.COMPLETED) {
            throw Api.invalid("无效订单只能恢复为已完成");
        }
        boolean voiding = next == Status.VOID;
        if (orders.change(id, version, previous, next, voiding ? actor.id() : null,
                voiding ? LocalDateTime.now(BUSINESS_ZONE) : null) != 1) {
            throw Api.conflict("订单已变化，请刷新后重试");
        }
        Detail after = read(id, null, null);
        audit.record(actor, voiding ? VOID : UPDATE, ORDER, id, before.order(),
                Map.of("order", after.order(), "reason", reason.strip()));
        return after;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> overview(Actor actor, Filter query) {
        Filter scoped = scoped(actor, query);
        YearMonth current = YearMonth.now(BUSINESS_ZONE);
        LocalDate start = scoped.dateFrom() == null ? current.minusMonths(5).atDay(1) : scoped.dateFrom();
        LocalDate end = scoped.dateTo() == null ? current.atEndOfMonth() : scoped.dateTo();
        if (!actor.canManage()) {
            start = start.isBefore(current.minusMonths(5).atDay(1)) ? current.minusMonths(5).atDay(1) : start;
            end = end.isAfter(current.atEndOfMonth()) ? current.atEndOfMonth() : end;
        }
        if (start.isAfter(end) || java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end)) > 119) {
            throw Api.invalid("请选择有效的统计时间范围，最多 120 个月");
        }
        Filter window = new Filter(start,end,scoped.departmentId(),scoped.customerName(),
                scoped.orderNo(),scoped.employeeId(),scoped.status(),scoped.platformId());
        Map<String,OrderMapper.MonthRow> values = orders.months(window).stream()
                .collect(Collectors.toMap(OrderMapper.MonthRow::month, Function.identity()));
        List<Month> months = new ArrayList<>();
        BigDecimal previous = ZERO;
        for (YearMonth month = YearMonth.from(start); !month.isAfter(YearMonth.from(end)); month = month.plusMonths(1)) {
            OrderMapper.MonthRow row = values.get(month.toString());
            BigDecimal amount = row == null ? ZERO : row.amount();
            BigDecimal growth = previous.signum() == 0 ? null : amount.subtract(previous)
                    .multiply(BigDecimal.valueOf(100)).divide(previous, 2, RoundingMode.HALF_UP);
            months.add(new Month(month.toString(),row == null ? 0 : row.count(),amount,growth));
            previous = amount;
        }
        var result = new LinkedHashMap<String,Object>();
        result.put("period", Map.of("dateFrom", start, "dateTo", end));
        result.put("effective",orders.effective(window));
        result.put("months",months);
        result.put("customerRanking",orders.customers(window));
        if (actor.canManage()) {
            result.put("employeeRanking",orders.employees(window));
        }
        return result;
    }

    @Transactional
    public byte[] export(Actor actor, Filter query) {
        Filter filter = scoped(actor, query);
        long count = orders.count(filter);
        if (count > EXPORT_ORDERS) {
            throw Api.invalid("导出最多 5000 笔，请缩小查询范围");
        }
        List<Row> rows = orders.list(filter,EXPORT_ORDERS,0);
        List<Line> lines = orders.exportLines(filter,EXPORT_LINES+1);
        if (lines.size() > EXPORT_LINES) {
            throw Api.invalid("导出最多 50000 条明细，请缩小查询范围");
        }
        Totals effective = orders.effective(filter);
        byte[] workbook = OrderWorkbook.build(rows,lines,effective);
        audit.record(actor, EXPORT, ORDER, 0, null, Map.of("orders",rows.size(),"lines",lines.size()));
        return workbook;
    }

    /** 表格导入：一行一条明细，相同「外部单号」合并为一笔订单。 */
    @Transactional
    public ImportResult importOrders(Actor actor, byte[] bytes) {
        OrderImport.Table table = OrderImport.read(bytes);
        Map<String,List<OrderImport.Row>> groups = new LinkedHashMap<>();
        for (OrderImport.Row row : table.rows()) {
            String key = row.externalNo().isBlank() ? "\u0000" + row.line() : row.externalNo().strip();
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        if (groups.size() > IMPORT_ORDERS) {
            throw Api.invalid("单次最多导入 " + IMPORT_ORDERS + " 笔订单，请拆分文件");
        }
        int importedOrders = 0, importedLines = 0, failed = 0;
        List<String> created = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (var entry : groups.entrySet()) {
            try {
                Detail detail = create(actor, importOrder(actor, entry.getValue()));
                importedOrders++;
                importedLines += detail.items().size();
                created.add(detail.order().orderNo());
            } catch (Api.Failure failure) {
                failed++;
                String label = entry.getKey().startsWith("\u0000")
                        ? "第 " + entry.getValue().get(0).line() + " 行"
                        : "外部单号 " + entry.getKey();
                errors.add(label + "：" + failure.getMessage());
            }
        }
        audit.record(actor, CREATE, ORDER, 0, null,
                Map.of("importedOrders", importedOrders, "importedLines", importedLines, "failedOrders", failed));
        return new ImportResult(importedOrders, importedLines, created, errors);
    }

    @Transactional(readOnly=true)
    public byte[] importTemplate() {
        return OrderWorkbook.template();
    }

    private Create importOrder(Actor actor, List<OrderImport.Row> rows) {
        LocalDate date = null;
        String customerName = null;
        String employeeNo = null;
        String platformCode = null;
        Status status = null;
        List<InputLine> items = new ArrayList<>();
        for (OrderImport.Row row : rows) {
            LocalDate rowDate = importDate(row);
            String rowCustomer = required(row.customer(), row, "客户名称");
            Status rowStatus = row.status().isBlank() ? Status.PENDING : statusOf(row.status(), row);
            String rowPlatform = row.platformCode().isBlank() ? null : row.platformCode().strip();
            if (date != null && !date.equals(rowDate)) {
                throw Api.invalid("同一订单的订单日期不一致（第 " + row.line() + " 行）");
            }
            if (customerName != null && !customerName.equals(rowCustomer)) {
                throw Api.invalid("同一订单的客户名称不一致（第 " + row.line() + " 行）");
            }
            if (status != null && status != rowStatus) {
                throw Api.invalid("同一订单的订单状态不一致（第 " + row.line() + " 行）");
            }
            if (!Objects.equals(platformCode, rowPlatform)) {
                if (platformCode != null) {
                    throw Api.invalid("同一订单的销售平台不一致（第 " + row.line() + " 行）");
                }
                platformCode = rowPlatform;
            }
            date = rowDate;
            customerName = rowCustomer;
            status = rowStatus;
            if (!row.employeeNo().isBlank()) {
                String value = row.employeeNo().strip();
                if (employeeNo != null && !employeeNo.equals(value)) {
                    throw Api.invalid("同一订单的经办人不一致（第 " + row.line() + " 行）");
                }
                employeeNo = value;
            }
            var product = catalog.productBySku(required(row.sku(), row, "商品SKU"));
            if (product == null || !product.enabled()) {
                throw Api.invalid("第 " + row.line() + " 行商品SKU不存在或已停售：" + row.sku().strip());
            }
            items.add(new InputLine(null, product.id(), quantity(row)));
        }
        Long employee = employeeNo == null ? null : resolveEmployee(employeeNo);
        var customer = catalog.customerByName(customerName,
                employee == null ? actor.employeeId() : employee);
        if (customer == null) {
            throw Api.invalid("客户名称不存在：" + customerName);
        }
        if (!customer.enabled()) {
            throw Api.invalid("客户已停用：" + customerName);
        }
        Long platformId = platformCode == null ? null : resolvePlatform(platformCode);
        return new Create(date, customer.id(), employee, platformId, status, items);
    }

    private Long resolveEmployee(String employeeNo) {
        var employee = catalog.employeeByNo(employeeNo);
        if (employee == null) {
            throw Api.invalid("经办人工号不存在：" + employeeNo);
        }
        if (employee.status() != Catalog.Employment.ACTIVE) {
            throw Api.invalid("经办人不在职：" + employeeNo);
        }
        return employee.id();
    }

    private Long resolvePlatform(String code) {
        var platform = platforms.byCode(code);
        if (platform == null) {
            throw Api.invalid("平台编码不存在：" + code);
        }
        if (!platform.enabled()) {
            throw Api.invalid("平台已停用：" + code);
        }
        return platform.id();
    }

    private LocalDate importDate(OrderImport.Row row) {
        String value = required(row.date(), row, "订单日期");
        try {
            return date(LocalDate.parse(value.length() > 10 ? value.substring(0, 10) : value));
        } catch (java.time.format.DateTimeParseException failure) {
            throw Api.invalid("第 " + row.line() + " 行订单日期格式应为 yyyy-MM-dd");
        }
    }

    private Status statusOf(String value, OrderImport.Row row) {
        String text = value.strip();
        for (Status status : Status.values()) {
            if (status.name().equalsIgnoreCase(text) || status.label().equals(text)) {
                return status;
            }
        }
        throw Api.invalid("第 " + row.line() + " 行订单状态须为 已完成/未完成/待返回/无效 之一");
    }

    private int quantity(OrderImport.Row row) {
        String value = required(row.quantity(), row, "数量");
        try {
            int quantity = Integer.parseInt(value.strip());
            if (quantity < 1 || quantity > 1000000) {
                throw new NumberFormatException("out of range");
            }
            return quantity;
        } catch (NumberFormatException failure) {
            throw Api.invalid("第 " + row.line() + " 行数量须为 1 至 1000000 的整数");
        }
    }

    private String required(String value, OrderImport.Row row, String column) {
        if (value == null || value.isBlank()) {
            throw Api.invalid("第 " + row.line() + " 行缺少" + column);
        }
        return value.strip();
    }

    private Detail read(long id, Long employee, Long department) {
        Row row = Api.required(orders.one(id, employee, department));
        return new Detail(row, orders.lines(id));
    }

    private List<Line> priceLines(List<InputLine> inputs, Map<Long,Line> original) {
        List<Line> lines = new ArrayList<>(inputs.size());
        Set<Long> seen = new HashSet<>();
        int sequence = 0;
        for (InputLine input : inputs) {
            Line prior = input.lineId() == null ? null : original.get(input.lineId());
            if (input.lineId() != null && (prior == null || !seen.add(input.lineId()))) {
                throw Api.invalid("明细编号不属于当前订单或重复");
            }
            BigDecimal unitPrice;
            String name;
            if (prior != null && prior.productId() == input.productId()) {
                unitPrice = prior.unitPrice();
                name = prior.productName();
            } else {
                var product = catalog.product(input.productId(), true);
                if (product == null || !product.enabled()) {
                    throw Api.invalid("第 " + (sequence + 1) + " 行请选择在售产品");
                }
                unitPrice = product.unitPrice();
                name = product.name();
            }
            BigDecimal amount = money(unitPrice.multiply(BigDecimal.valueOf(input.quantity())));
            lines.add(new Line(prior == null ? 0 : prior.lineId(),0,input.productId(),name,++sequence,
                    input.quantity(),unitPrice,amount));
        }
        return lines;
    }

    private BigDecimal total(List<Line> lines) {
        return money(lines.stream().map(Line::lineAmount).reduce(ZERO,BigDecimal::add));
    }

    private BigDecimal money(BigDecimal value) {
        BigDecimal amount = value.setScale(2, RoundingMode.UNNECESSARY);
        if (amount.precision() > 18 || amount.signum() < 0) {
            throw Api.invalid("金额超出可保存的范围，请减少数量");
        }
        return amount;
    }

    private Long platform(Long id) {
        if (id == null) {
            return null;
        }
        var platform = platforms.byId(id);
        if (platform == null || !platform.enabled()) {
            throw Api.invalid("请选择启用的销售平台");
        }
        return platform.id();
    }

    private void validateCustomer(long customerId, Long scope) {
        var customer = catalog.customer(customerId,scope,true);
        if (customer == null || !customer.enabled()) {
            throw Api.invalid("请选择可见且启用的客户");
        }
    }

    private long requireEmployee(Long id) {
        if (id == null) { throw Api.invalid("请选择经办人"); }
        return id;
    }

    private long requireActorEmployee(Actor actor) {
        if (actor.employeeId() == null) { throw Api.denied(); }
        return actor.employeeId();
    }

    private Long employeeScope(Actor actor) {
        return actor.staff() ? requireActorEmployee(actor) : null;
    }

    private Long departmentScope(Actor actor) {
        if (!actor.manager()) { return null; }
        if (actor.departmentId() == null) { throw Api.denied(); }
        return actor.departmentId();
    }

    private void requireManage(Actor actor, long orderDepartmentId) {
        if (actor.owner()) { return; }
        if (actor.manager() && actor.departmentId() != null && actor.departmentId() == orderDepartmentId) { return; }
        throw Api.denied();
    }

    private LocalDate date(LocalDate value) {
        if (value.getYear() < 1000 || value.isAfter(LocalDate.now(BUSINESS_ZONE))) {
            throw Api.invalid("订单日期不得晚于今天");
        }
        return value;
    }

    private void checkVersion(Row row, long version) {
        if (row.version() != version) {
            throw Api.conflict("订单状态或版本已变化，请刷新后重试");
        }
    }

    private Filter scoped(Actor actor, Filter filter) {
        Long employee = employeeScope(actor);
        Long department = departmentScope(actor);
        if (department == null) {
            department = filter.departmentId();
        }
        if (employee != null && filter.employeeId() != null && !employee.equals(filter.employeeId())) {
            throw Api.denied();
        }
        if (filter.dateFrom() != null && filter.dateTo() != null && filter.dateFrom().isAfter(filter.dateTo())) {
            throw Api.invalid("开始日期不能晚于结束日期");
        }
        return new Filter(filter.dateFrom(),filter.dateTo(),department,Api.search(filter.customerName()),
                Api.search(filter.orderNo()),employee == null ? filter.employeeId() : employee,filter.status(),
                filter.platformId());
    }
}
