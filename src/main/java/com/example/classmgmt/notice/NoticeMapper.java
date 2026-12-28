package com.example.classmgmt.notice;

import com.example.classmgmt.notice.NoticeModels.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface NoticeMapper {
    @Insert("""
        INSERT INTO notice (class_id, author_id, title, body)
        VALUES (#{classId}, #{actor}, #{title}, #{body})
        """)
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void publish(Key key, long classId, long actor, String title, String body);

    @Insert("""
        INSERT INTO notice_event (class_id, notice_id, handed_off_at)
        VALUES (#{classId}, #{noticeId}, CURRENT_TIMESTAMP)
        """)
    void recordHandoff(long classId, long noticeId);

    String LIST_FROM = """
        FROM notice n
        LEFT JOIN notice_read r ON r.notice_id = n.id AND r.user_id = #{actor}
        WHERE n.class_id = #{classId}
        """;

    @Select("SELECT COUNT(*) " + LIST_FROM + " AND (#{unreadOnly} = FALSE OR r.user_id IS NULL)")
    long count(long classId, long actor, boolean unreadOnly);

    @Select("""
        SELECT n.id, n.title,
               COALESCE((SELECT u.display_name FROM user_account u WHERE u.id = n.author_id), '已注销用户') AS author,
               n.created_at, (r.user_id IS NULL) AS unread,
               (SELECT COUNT(*) FROM notice_reply p WHERE p.notice_id = n.id) AS replyCount
        """ + LIST_FROM + """
          AND (#{unreadOnly} = FALSE OR r.user_id IS NULL)
        ORDER BY n.id DESC LIMIT #{size} OFFSET #{offset}
        """)
    List<Item> list(long classId, long actor, boolean unreadOnly, int size, long offset);

    @Select("SELECT class_id FROM notice WHERE id = #{id}")
    Long classId(long id);

    // 与班级角色变更共用班级行锁，同时锁定即将修改的公告。
    @Select("""
        SELECT c.id FROM class_info c JOIN notice n ON n.class_id = c.id
        WHERE n.id = #{id} FOR UPDATE
        """)
    Long lockNoticeAndClass(long id);

    @Update("UPDATE notice SET title = #{title}, body = #{body} WHERE id = #{id}")
    void edit(long id, String title, String body);

    @Delete("DELETE FROM notice_read WHERE notice_id = #{id}")
    void deleteReads(long id);

    @Delete("DELETE FROM notice_reply WHERE notice_id = #{id}")
    void deleteReplies(long id);

    @Delete("DELETE FROM notice_event WHERE notice_id = #{id}")
    void deleteEvent(long id);

    @Delete("DELETE FROM notice WHERE id = #{id}")
    void delete(long id);

    @Select("""
        SELECT n.id, n.class_id, n.title, n.body, COALESCE(u.display_name, '已注销用户') AS author, n.created_at
        FROM notice n LEFT JOIN user_account u ON u.id = n.author_id WHERE n.id = #{id}
        """)
    Detail detail(long id);

    @Insert("""
        INSERT INTO notice_read (notice_id, user_id) VALUES (#{id}, #{actor})
        ON DUPLICATE KEY UPDATE read_at = read_at
        """)
    void markRead(long id, long actor);

    String REPLIES = """
        SELECT p.id, p.body, COALESCE(u.display_name, '已注销用户') AS author, p.created_at
        FROM notice_reply p LEFT JOIN user_account u ON u.id = p.author_id
        """;

    @Select(REPLIES + " WHERE p.notice_id = #{id} ORDER BY p.id")
    List<Reply> replies(long id);

    @Insert("INSERT INTO notice_reply (notice_id, author_id, body) VALUES (#{id}, #{actor}, #{body})")
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void insertReply(Key key, long id, long actor, String body);

    @Select(REPLIES + " WHERE p.id = #{id}")
    Reply reply(long id);
}
