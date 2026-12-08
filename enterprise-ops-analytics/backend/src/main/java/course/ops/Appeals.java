package course.ops;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

final class Appeals {
    private Appeals() {}

    enum Status {
        OPEN("待处理"), ACCEPTED("已通过"), REJECTED("已驳回"), WITHDRAWN("已撤回");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    record Filter(Status status, Long employeeId, Long orderId) {}

    record Row(long id, long orderId, String orderNo, LocalDate businessDate, BigDecimal orderAmount,
               Orders.Status orderStatus, long employeeId, String employeeName, long departmentId,
               String departmentName, String reason, BigDecimal expectedAmount, Status status,
               String handlerName, String handleNote, LocalDateTime createdAt, LocalDateTime handledAt,
               long version) {}

    record Input(@NotNull(message="请选择要申诉的订单") @Positive(message="订单编号无效") Long orderId,
                 @NotBlank(message="请填写申诉理由") @Size(max=500,message="申诉理由最多 500 字") String reason,
                 @DecimalMin(value="0.00",message="申诉金额不能为负数")
                 @Digits(integer=16,fraction=2,message="申诉金额最多 16 位整数和 2 位小数") BigDecimal expectedAmount) {}

    record Decision(@NotNull(message="请选择处理结果") Status status,
                    @NotNull(message="缺少申诉版本") @PositiveOrZero(message="版本无效") Long expectedVersion,
                    @NotBlank(message="请填写处理意见") @Size(max=500,message="处理意见最多 500 字") String note) {}

    record Page(List<Row> list, long total, int page, int pageSize, long pending) {}
}