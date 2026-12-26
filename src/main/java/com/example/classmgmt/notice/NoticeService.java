package com.example.classmgmt.notice;

import com.example.classmgmt.classmanage.service.ClassService;
import com.example.classmgmt.message.service.PushService;
import com.example.classmgmt.notice.NoticeModels.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class NoticeService {
    private final NoticeMapper mapper;
    private final ClassService classes;
    private final PushService pushes;

    public NoticeService(NoticeMapper mapper, ClassService classes, PushService pushes) {
        this.mapper = mapper;
        this.classes = classes;
        this.pushes = pushes;
    }

    @Transactional
    public Detail publish(long actor, Publish request) {
        long classId = request.classId();
        if (!classes.isAdmin(classId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有本班管理员可以发布公告。");
        }
        Key key = new Key();
        String title = request.title().strip();
        String body = request.body().strip();
        mapper.publish(key, classId, actor, title, body);
        mapper.markRead(key.id, actor);
        // 事务内交给消息模块，提交后由消息模块投递。
        pushes.queueNotice(classId, key.id, title, body);
        mapper.recordHandoff(classId, key.id);
        return mapper.detail(key.id);
    }

    public Page list(long actor, long classId, int page, int size, boolean unread) {
        if (classId <= 0 || page < 1 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查班级编号、页码和每页条数。");
        }
        requireMember(classId, actor);
        long pending = mapper.count(classId, actor, true);
        long total = unread ? pending : mapper.count(classId, actor, false);
        return new Page(mapper.list(classId, actor, unread, size, (long) (page - 1) * size),
                        total, pending, page, size);
    }

    public Detail detail(long actor, long id) {
        checkAccess(id, actor);
        return mapper.detail(id);
    }

    @Transactional
    public Detail edit(long actor, long id, Edit request) {
        requireAdminForUpdate(id, actor);
        mapper.edit(id, request.title().strip(), request.body().strip());
        return mapper.detail(id);
    }

    @Transactional
    public void delete(long actor, long id) {
        requireAdminForUpdate(id, actor);
        // 旧版 06 没有级联删除，先清理关联记录；不改消息模块的历史回执。
        mapper.deleteReads(id);
        mapper.deleteReplies(id);
        mapper.deleteEvent(id);
        mapper.delete(id);
    }

    private void requireAdminForUpdate(long id, long actor) {
        Long classId = mapper.lockNoticeAndClass(id);
        if (classId == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "公告不存在。");
        if (!classes.isAdmin(classId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有本班管理员可以编辑或删除公告。");
        }
    }

    @Transactional
    public void markRead(long actor, long id) {
        checkAccess(id, actor);
        mapper.markRead(id, actor);
    }

    public List<Reply> replies(long actor, long id) {
        checkAccess(id, actor);
        return mapper.replies(id);
    }

    @Transactional
    public Reply reply(long actor, long id, Comment comment) {
        checkAccess(id, actor);
        Key key = new Key();
        mapper.insertReply(key, id, actor, comment.body().strip());
        return mapper.reply(key.id);
    }

    private void checkAccess(long id, long actor) {
        Long classId = mapper.classId(id);
        if (classId == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "公告不存在。");
        requireMember(classId, actor);
    }

    private void requireMember(long classId, long actor) {
        if (!classes.isMember(classId, actor)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "你不是该班成员。");
        }
    }
}
