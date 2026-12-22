package com.example.classmgmt.application.mapper;

import com.example.classmgmt.application.entity.ApplicationModels.ApplicationRow;
import com.example.classmgmt.application.entity.ApplicationModels.ApplicationView;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ApplicationMapper {
    @Insert("""
        INSERT INTO class_application (class_id, applicant_id, status, pending_key, created_at)
        VALUES (#{classId}, #{applicantId}, 'PENDING', #{pendingKey}, CURRENT_TIMESTAMP)
        """)
    int insertPending(@Param("classId") long classId, @Param("applicantId") long applicantId,
                      @Param("pendingKey") String pendingKey);

    @Select("""
        SELECT id, class_id AS classId, applicant_id AS applicantId, status, pending_key AS pendingKey,
               reviewer_id AS reviewerId, decision_reason AS reason,
               created_at AS createdAt, reviewed_at AS reviewedAt
        FROM class_application WHERE id = #{id}
        """)
    ApplicationRow findById(long id);

    @Select("""
        SELECT id, class_id AS classId, applicant_id AS applicantId, status, pending_key AS pendingKey,
               reviewer_id AS reviewerId, decision_reason AS reason,
               created_at AS createdAt, reviewed_at AS reviewedAt
        FROM class_application WHERE pending_key = #{pendingKey}
        """)
    ApplicationRow findPendingByKey(String pendingKey);

    @Update("""
        UPDATE class_application
        SET status = #{status}, pending_key = NULL, reviewer_id = #{reviewerId},
            decision_reason = #{reason}, reviewed_at = CURRENT_TIMESTAMP
        WHERE id = #{id} AND status = 'PENDING'
        """)
    int decide(@Param("id") long id, @Param("status") String status, @Param("reviewerId") long reviewerId,
               @Param("reason") String reason);

    @Select("""
        SELECT a.id, a.class_id AS classId, c.name AS className, a.status,
               a.applicant_id AS applicantId, u.display_name AS applicantName, u.student_no AS studentNo,
               a.reviewer_id AS reviewerId, r.display_name AS reviewerName,
               a.decision_reason AS reason, a.created_at AS createdAt, a.reviewed_at AS reviewedAt
        FROM class_application a
        JOIN class_info c ON c.id = a.class_id
        JOIN user_account u ON u.id = a.applicant_id
        LEFT JOIN user_account r ON r.id = a.reviewer_id
        WHERE a.id = #{id}
        """)
    ApplicationView findView(long id);

    @Select({
        "<script>",
        "SELECT a.id, a.class_id AS classId, c.name AS className, a.status,",
        "       a.applicant_id AS applicantId, u.display_name AS applicantName, u.student_no AS studentNo,",
        "       a.reviewer_id AS reviewerId, r.display_name AS reviewerName,",
        "       a.decision_reason AS reason, a.created_at AS createdAt, a.reviewed_at AS reviewedAt",
        "FROM class_application a",
        "JOIN class_info c ON c.id = a.class_id",
        "JOIN user_account u ON u.id = a.applicant_id",
        "LEFT JOIN user_account r ON r.id = a.reviewer_id",
        "WHERE a.class_id = #{classId}",
        "<if test='status != null'>AND a.status = #{status}</if>",
        "ORDER BY a.created_at DESC, a.id DESC",
        "LIMIT #{limit} OFFSET #{offset}",
        "</script>"
    })
    List<ApplicationView> listByClass(@Param("classId") long classId, @Param("status") String status,
                                      @Param("limit") int limit, @Param("offset") int offset);

    @Select({
        "<script>",
        "SELECT COUNT(*) FROM class_application a",
        "WHERE a.class_id = #{classId}",
        "<if test='status != null'>AND a.status = #{status}</if>",
        "</script>"
    })
    long countByClass(@Param("classId") long classId, @Param("status") String status);

    @Select("""
        SELECT a.id, a.class_id AS classId, c.name AS className, a.status,
               a.applicant_id AS applicantId, u.display_name AS applicantName, u.student_no AS studentNo,
               a.reviewer_id AS reviewerId, r.display_name AS reviewerName,
               a.decision_reason AS reason, a.created_at AS createdAt, a.reviewed_at AS reviewedAt
        FROM class_application a
        JOIN class_info c ON c.id = a.class_id
        JOIN user_account u ON u.id = a.applicant_id
        LEFT JOIN user_account r ON r.id = a.reviewer_id
        WHERE a.applicant_id = #{applicantId}
        ORDER BY a.created_at DESC, a.id DESC
        """)
    List<ApplicationView> listMine(long applicantId);
}
