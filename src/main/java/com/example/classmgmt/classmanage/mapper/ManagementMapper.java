package com.example.classmgmt.classmanage.mapper;

import com.example.classmgmt.classmanage.entity.ClassModels.*;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface ManagementMapper {
    @Select("SELECT id, display_name AS displayName FROM user_account WHERE id = #{userId}")
    Identity identity(long userId);

    @Select("""
        SELECT c.id, c.name, c.description, m.member_role AS role,
               CASE WHEN m.member_role = 'ADMIN' THEN c.invite_code END AS inviteCode
        FROM class_info c JOIN class_member m ON m.class_id = c.id
        WHERE m.user_id = #{userId} ORDER BY c.id DESC
        """)
    List<Classroom> mine(long userId);

    @Select("SELECT id, name FROM class_info WHERE invite_code = #{code}")
    Preview preview(String code);

    @Select("SELECT id FROM class_info WHERE id = #{classId} FOR UPDATE")
    Long lockClass(long classId);

    @Select("SELECT member_role FROM class_member WHERE class_id = #{classId} AND user_id = #{userId}")
    String role(@Param("classId") long classId, @Param("userId") long userId);

    @Select("""
        SELECT u.id AS userId, u.display_name AS displayName, u.student_no AS studentNo, m.member_role AS role
        FROM class_member m JOIN user_account u ON u.id = m.user_id
        WHERE m.class_id = #{classId}
        ORDER BY m.member_role, u.id
        """)
    List<Member> members(long classId);

    @Select("SELECT user_id FROM class_member WHERE class_id = #{classId} ORDER BY user_id")
    List<Long> memberIds(long classId);

    @Select("SELECT COUNT(*) FROM class_member WHERE class_id = #{classId} AND member_role = 'ADMIN'")
    int adminCount(long classId);

    @Insert("""
        INSERT INTO class_info (name, description, invite_code, creator_id)
        VALUES (#{settings.name}, #{settings.description}, #{code}, #{creator})
        """)
    void insertClass(@Param("settings") Settings settings, @Param("code") String code, @Param("creator") long creator);

    @Insert("INSERT INTO class_member (class_id, user_id, member_role) VALUES (#{classId}, #{userId}, #{role})")
    void insertMember(@Param("classId") long classId, @Param("userId") long userId, @Param("role") String role);

    @Insert("""
        INSERT INTO class_member (class_id, user_id, member_role) VALUES (#{classId}, #{userId}, 'MEMBER')
        ON DUPLICATE KEY UPDATE member_role = member_role
        """)
    void joinIfAbsent(@Param("classId") long classId, @Param("userId") long userId);

    @Update("UPDATE class_info SET name = #{settings.name}, description = #{settings.description} WHERE id = #{classId}")
    void update(@Param("classId") long classId, @Param("settings") Settings settings);

    @Delete("DELETE FROM class_member WHERE class_id = #{classId} AND user_id = #{userId}")
    void remove(@Param("classId") long classId, @Param("userId") long userId);
}
