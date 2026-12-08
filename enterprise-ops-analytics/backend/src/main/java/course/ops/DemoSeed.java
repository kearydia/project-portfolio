package course.ops;

import course.ops.Accounts.Role;
import course.ops.AuditMapper.Action;
import course.ops.AuditMapper.Resource;
import course.ops.Catalog.*;
import course.ops.SessionAccess.Actor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(prefix = "ops.demo", name = "seed", havingValue = "true")
class DemoSeed implements ApplicationRunner {
    private final AccountMapper accounts;
    private final AccountService accountService;
    private final CatalogMapper catalog;
    private final CatalogService catalogService;
    private final AuditService audit;
    private final String ownerPassword;
    private final String eastPassword;
    private final String westPassword;

    DemoSeed(AccountMapper accounts, AccountService accountService, CatalogMapper catalog, CatalogService catalogService,
             AuditService audit, @Value("${OPS_DEMO_ADMIN_PASSWORD:}") String ownerPassword,
             @Value("${OPS_DEMO_EAST_PASSWORD:}") String eastPassword,
             @Value("${OPS_DEMO_WEST_PASSWORD:}") String westPassword) {
        this.accounts = accounts;
        this.accountService = accountService;
        this.catalog = catalog;
        this.catalogService = catalogService;
        this.audit = audit;
        this.ownerPassword = ownerPassword;
        this.eastPassword = eastPassword;
        this.westPassword = westPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (accounts.count(null) != 0 || catalog.departmentCount(null) != 0 || catalog.employeeCount(null, null) != 0
                || catalog.customerCount(null, null) != 0 || catalog.productCount(null, null) != 0) {
            throw new IllegalStateException("模拟种子要求空白课程库，未执行种子写入");
        }
        if (ownerPassword.equals(eastPassword) || ownerPassword.equals(westPassword) || eastPassword.equals(westPassword)) {
            throw Api.invalid("三个演示账号须配置各自独立的密码");
        }
        accounts.insert("demo_owner", "模拟演示老板", accountService.hashPassword(ownerPassword), Role.OWNER, true, null);
        long ownerId = accounts.insertedId();
        Actor owner = new Actor(ownerId, "demo_owner", Role.OWNER, null, null);
        audit.record(owner, Action.CREATE, Resource.USER, ownerId, null, accounts.byId(ownerId).view());
        seedSide(owner, "东区", "01", eastPassword);
        seedSide(owner, "西区", "02", westPassword);
        catalogService.createProduct(owner, new ProductInput("DEMO-01", "模拟演示产品甲",
                new java.math.BigDecimal("19.90"), true));
        catalogService.createProduct(owner, new ProductInput("DEMO-02", "模拟演示产品乙",
                new java.math.BigDecimal("89.00"), true));
    }

    private void seedSide(Actor owner, String side, String suffix, String password) {
        Department department = catalogService.createDepartment(owner, new DepartmentInput("模拟演示" + side, true));
        Employee staff = catalogService.createEmployee(owner, new EmployeeInput("DEMO-" + suffix,
                "模拟演示收货员" + side, department.id(), Employment.ACTIVE));
        Employee manager = catalogService.createEmployee(owner, new EmployeeInput("DEMO-" + suffix + "M",
                "模拟演示负责人" + side, department.id(), Employment.ACTIVE));
        accountService.create(owner, new Accounts.Create("demo_staff" + suffix, staff.name(), password,
                Role.STAFF, true, staff.id()));
        accountService.create(owner, new Accounts.Create("demo_manager" + suffix, manager.name(), password,
                Role.MANAGER, true, manager.id()));
        catalogService.createCustomer(owner, new CustomerInput("模拟演示客户" + side, staff.id(), true));
    }
}