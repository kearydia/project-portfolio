package course.ops;

import course.ops.Platforms.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PlatformMapper {
    String COLUMNS = "id, code, name, kind, contact, enabled, token_hint, token_issued_at, last_sync_at";
    String SEARCH = " WHERE (#{q} IS NULL OR name LIKE #{q} ESCAPE '!' OR code LIKE #{q} ESCAPE '!')";

    @Select("SELECT " + COLUMNS + " FROM sales_platforms" + SEARCH + " ORDER BY enabled DESC, id DESC LIMIT #{size} OFFSET #{offset}")
    List<Platform> list(@Param("q") String q, @Param("size") int size, @Param("offset") long offset);

    @Select("SELECT COUNT(*) FROM sales_platforms" + SEARCH)
    long count(@Param("q") String q);

    @Select("SELECT " + COLUMNS + " FROM sales_platforms WHERE id=#{id}")
    Platform byId(long id);

    @Select("SELECT " + COLUMNS + " FROM sales_platforms WHERE code=#{code}")
    Platform byCode(String code);

    @Select("SELECT " + COLUMNS + " FROM sales_platforms WHERE token_hash=#{hash} AND enabled=1")
    Platform byToken(String hash);

    @Select("SELECT id, code, name FROM sales_platforms WHERE enabled=1 ORDER BY name, id")
    List<Option> options();

    @Select("SELECT COUNT(*) FROM sales_platforms WHERE code=#{code} AND id<>#{id}")
    long codeTaken(@Param("code") String code, @Param("id") long id);

    @Insert("""
            INSERT INTO sales_platforms(code,name,kind,contact,enabled,token_hash,token_hint,token_issued_at)
            VALUES(#{code},#{name},#{kind},#{contact},#{enabled},#{hash},#{hint},#{issuedAt})
            """)
    void insert(String code, String name, Kind kind, String contact, boolean enabled,
                String hash, String hint, LocalDateTime issuedAt);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Update("UPDATE sales_platforms SET code=#{code},name=#{name},kind=#{kind},contact=#{contact},enabled=#{enabled} WHERE id=#{id}")
    void update(long id, String code, String name, Kind kind, String contact, boolean enabled);

    @Delete("DELETE FROM sales_platforms WHERE id=#{id}")
    void delete(long id);

    @Update("UPDATE sales_platforms SET token_hash=#{hash},token_hint=#{hint},token_issued_at=#{at} WHERE id=#{id}")
    void setToken(long id, String hash, String hint, LocalDateTime at);

    @Update("UPDATE sales_platforms SET last_sync_at=#{at} WHERE id=#{id}")
    void touchSync(long id, LocalDateTime at);
}