package com.example.classmgmt.classmanage.mapper;

import com.example.classmgmt.classmanage.entity.ClassModels.Preview;
import com.example.classmgmt.classmanage.entity.ClassModels.UserPermission;
import com.example.classmgmt.classmanage.entity.ClassSummary;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AdminMapper {
    @Select("""
        SELECT u.id, u.account, u.display_name AS displayName,
               CASE WHEN u.id = #{adminId} OR g.user_id IS NOT NULL THEN TRUE ELSE FALSE END AS canCreate
        FROM user_account u LEFT JOIN class_creator g ON g.user_id = u.id
        WHERE u.account IS NOT NULL AND u.password_hash IS NOT NULL
        ORDER BY u.id
        """)
    List<UserPermission> users(long adminId);

    @Select("SELECT COUNT(*) FROM class_creator WHERE user_id = #{userId}")
    boolean granted(long userId);

    @Select("SELECT account FROM user_account WHERE id = #{id} AND account IS NOT NULL AND password_hash IS NOT NULL FOR UPDATE")
    String lockAccount(long id);

    @Select("""
        SELECT c.id, c.name FROM class_info c
        WHERE c.creator_id = #{userId} OR EXISTS (
            SELECT 1 FROM class_member m WHERE m.class_id = c.id AND m.user_id = #{userId}
        )
        ORDER BY c.id FOR UPDATE
        """)
    List<Preview> lockAffectedClasses(long userId);

    @Select("""
        SELECT user_id FROM class_member
        WHERE class_id = #{classId} AND member_role = 'ADMIN' AND user_id <> #{userId}
        ORDER BY user_id LIMIT 1 FOR UPDATE
        """)
    Long remainingAdmin(@Param("classId") long classId, @Param("userId") long userId);

    @Update("UPDATE class_info SET creator_id = #{successor} WHERE id = #{classId} AND creator_id = #{userId}")
    void transferCreator(@Param("classId") long classId, @Param("userId") long userId, @Param("successor") long successor);

    @Delete("DELETE FROM class_member WHERE user_id = #{id}")
    void removeMemberships(long id);

    @Delete("DELETE FROM class_application WHERE applicant_id = #{id}")
    void deleteOwnApplications(long id);

    @Update("UPDATE class_application SET reviewer_id = NULL WHERE reviewer_id = #{id}")
    void clearReviewer(long id);

    @Delete("DELETE FROM push_log WHERE recipient_id = #{id}")
    void deleteInbox(long id);

    @Delete("DELETE FROM account_email WHERE user_id = #{id}")
    void deleteEmail(long id);

    @Delete("DELETE FROM third_party_account WHERE user_id = #{id}")
    void deleteBindings(long id);

    @Delete("DELETE FROM user_account WHERE id = #{id}")
    void deleteAccount(long id);

    @Insert("INSERT INTO class_creator (user_id) VALUES (#{userId})")
    void grant(long userId);

    @Delete("DELETE FROM class_creator WHERE user_id = #{userId}")
    void revoke(long userId);

    @Select("""
        SELECT c.id, c.name, c.description, COUNT(m.user_id) AS memberCount
        FROM class_info c LEFT JOIN class_member m ON m.class_id = c.id
        GROUP BY c.id, c.name, c.description ORDER BY c.id DESC
        """)
    List<ClassSummary> classes();

    @Update("UPDATE class_member SET member_role = #{role} WHERE class_id = #{classId} AND user_id = #{userId}")
    void setRole(@Param("classId") long classId, @Param("userId") long userId, @Param("role") String role);

    @Select("SELECT name FROM class_info WHERE id = #{id} FOR UPDATE")
    String lockName(long id);

    @Delete("DELETE FROM class_application WHERE class_id = #{id}")
    void deleteApplications(long id);

    @Delete("DELETE FROM push_log WHERE class_id = #{id}")
    void deleteMessages(long id);

    @Delete("DELETE FROM class_member WHERE class_id = #{id}")
    void deleteMemberships(long id);

    @Delete("DELETE FROM class_info WHERE id = #{id}")
    void deleteClass(long id);
}
