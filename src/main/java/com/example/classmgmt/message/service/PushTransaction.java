package com.example.classmgmt.message.service;

import com.example.classmgmt.message.entity.PushModels.PushTask;
import com.example.classmgmt.message.mapper.PushMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 独立事务包装器。afterCommit 回调运行时原事务的连接仍绑定在当前线程，
 * 用 REQUIRES_NEW 挂起原事务，确保 dispatch 中的状态更新真正提交。
 */
@Service
public class PushTransaction {
    private final PushMapper mapper;

    public PushTransaction(PushMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 占用任务并提交，随后在事务外调用渠道。进程若在发送中途退出，
     * push_log 会保留 SENDING，定时任务据此标记 UNKNOWN 而不是直接重发。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PushTask claim(long taskId) {
        if (mapper.claim(taskId) == 0) {
            return null;
        }
        return mapper.findById(taskId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void run(Runnable action) {
        action.run();
    }
}
