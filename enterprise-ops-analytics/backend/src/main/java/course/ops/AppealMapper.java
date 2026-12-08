package course.ops;

import course.ops.Appeals.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface AppealMapper {
    String COLUMNS = """
            a.id,a.order_id,o.order_no,o.business_date,o.total_amount AS order_amount,o.status AS order_status,
            a.employee_id,e.name AS employee_name,a.department_id,d.name AS department_name,
            a.reason,a.expected_amount,a.status,u.display_name AS handler_name,a.handle_note,
            a.created_at,a.handled_at,a.version
            """;
    String FROM = """
            FROM performance_appeals a
            JOIN sales_orders o ON o.id=a.order_id
            JOIN employees e ON e.id=a.employee_id
            JOIN departments d ON d.id=a.department_id
            LEFT JOIN users u ON u.id=a.handler_id
            """;
    String FILTER = """
             WHERE (#{f.status} IS NULL OR a.status=#{f.status})
               AND (#{f.orderId} IS NULL OR a.order_id=#{f.orderId})
               AND (#{employee} IS NULL OR a.employee_id=#{employee})
               AND (#{department} IS NULL OR a.department_id=#{department})
               AND (#{f.employeeId} IS NULL OR a.employee_id=#{f.employeeId})
            """;

    @Select("SELECT " + COLUMNS + FROM + FILTER + " ORDER BY a.created_at DESC,a.id DESC LIMIT #{size} OFFSET #{offset}")
    List<Row> list(@Param("f") Filter f, @Param("employee") Long employee, @Param("department") Long department,
                   @Param("size") int size, @Param("offset") long offset);

    @Select("SELECT COUNT(*) " + FROM + FILTER)
    long count(@Param("f") Filter f, @Param("employee") Long employee, @Param("department") Long department);

    @Select("""
            SELECT COUNT(*) FROM performance_appeals a
             WHERE a.status='OPEN'
               AND (#{employee} IS NULL OR a.employee_id=#{employee})
               AND (#{department} IS NULL OR a.department_id=#{department})
            """)
    long pending(@Param("employee") Long employee, @Param("department") Long department);

    @Select("SELECT " + COLUMNS + FROM + " WHERE a.id=#{id}")
    Row one(long id);

    @Select("SELECT id FROM performance_appeals WHERE id=#{id} FOR UPDATE")
    Long lock(long id);

    @Select("SELECT COUNT(*) FROM performance_appeals WHERE order_id=#{order} AND employee_id=#{employee} AND status='OPEN'")
    long openFor(@Param("order") long order, @Param("employee") long employee);

    @Insert("""
            INSERT INTO performance_appeals(order_id,employee_id,department_id,reason,expected_amount)
            VALUES(#{order},#{employee},#{department},#{reason},#{amount})
            """)
    void insert(long order, long employee, long department, String reason, java.math.BigDecimal amount);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("UPDATE performance_appeals SET status='WITHDRAWN',version=version+1 WHERE id=#{id} AND version=#{version} AND status='OPEN'")
    int withdraw(long id, long version);

    @Update("""
            UPDATE performance_appeals SET status=#{status},handler_id=#{handler},handle_note=#{note},
                handled_at=#{at},version=version+1
            WHERE id=#{id} AND version=#{version} AND status='OPEN'
            """)
    int decide(long id, long version, Status status, long handler, String note, LocalDateTime at);
}