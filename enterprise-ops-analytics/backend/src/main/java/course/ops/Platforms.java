package course.ops;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

final class Platforms {
    private Platforms() {}

    enum Kind {
        MALL("电商平台"), SHOP("自营商城"), SOCIAL("社交电商"), OTHER("其他渠道");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    record Platform(long id, String code, String name, Kind kind, String contact, boolean enabled,
                    String tokenHint, LocalDateTime tokenIssuedAt, LocalDateTime lastSyncAt) {}

    record Option(long id, String code, String name) {}

    record Input(@NotBlank(message="请输入平台编码") @Size(max=40,message="平台编码过长") String code,
                 @NotBlank(message="请输入平台名称") @Size(max=80,message="平台名称过长") String name,
                 @NotNull(message="请选择平台类型") Kind kind,
                 @Size(max=120,message="对接联系人过长") String contact,
                 @NotNull(message="请选择启用状态") Boolean enabled) {}

    record Token(String token, String hint, LocalDateTime issuedAt) {}

    record InboundLine(@NotBlank(message="请填写商品SKU") @Size(max=40,message="商品SKU过长") String sku,
                       @NotNull(message="请填写数量") @Positive(message="数量须大于零")
                       @Max(value=1000000,message="数量不能超过一百万") Integer quantity) {}

    record Inbound(@NotBlank(message="请提供平台订单号") @Size(max=80,message="平台订单号过长") String externalOrderNo,
                   @NotNull(message="请提供订单日期") LocalDate businessDate,
                   @Size(max=120,message="客户名称过长") String customerName,
                   @NotBlank(message="请提供平台业务员工号") @Size(max=40,message="工号过长") String employeeNo,
                   Orders.Status status,
                   @NotEmpty(message="请提供订单明细") @Size(max=100,message="单笔订单最多 100 条明细")
                   List<@NotNull @Valid InboundLine> items) {}
}