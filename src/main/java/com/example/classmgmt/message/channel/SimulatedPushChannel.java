package com.example.classmgmt.message.channel;

import com.example.classmgmt.message.entity.PushModels.PushTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 开发与课堂演示渠道：只记录一条可查询的“渠道已受理”回执，不向真实手机发送。
 * 正式推送需要配置 PUSH_CHANNEL=WECOM 并填写企业微信机器人地址。
 */
@Component
public class SimulatedPushChannel implements PushChannel {
    private static final Logger log = LoggerFactory.getLogger(SimulatedPushChannel.class);

    @Override
    public String name() {
        return "SIMULATED";
    }

    @Override
    public SendResult send(PushTask task) {
        String receipt = "sim-" + task.id();
        log.info("模拟推送 task={} event={}:{} recipient={} title={} receipt={}",
            task.id(), task.eventType(), task.eventId(), task.recipientId(), task.title(), receipt);
        return SendResult.accepted(receipt);
    }
}
