package com.example.classmgmt.message.channel;

import com.example.classmgmt.message.entity.PushModels.PushTask;

public interface PushChannel {
    /** 与 push.channel、push_log.channel 中保存的值一致，使用大写。 */
    String name();

    SendResult send(PushTask task);
}
