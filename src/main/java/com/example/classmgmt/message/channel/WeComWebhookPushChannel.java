package com.example.classmgmt.message.channel;

import com.example.classmgmt.message.entity.PushModels.PushTask;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * 企业微信群机器人渠道。群机器人地址相当于凭据，只从环境变量读取，不写入仓库。
 * 收到 HTTP 200 且 errcode=0 视为渠道受理；HTTP 4xx/5xx 视为明确失败；
 * 连接中断或超时视为结果未知，系统不会自动重发。
 */
@Component
public class WeComWebhookPushChannel implements PushChannel {
    private final RestClient client = RestClient.builder().build();
    private final String webhookUrl;

    public WeComWebhookPushChannel(@Value("${push.wecom.webhook-url:}") String webhookUrl) {
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.strip();
    }

    @Override
    public String name() {
        return "WECOM";
    }

    @Override
    public SendResult send(PushTask task) {
        if (webhookUrl.isEmpty()) {
            return SendResult.failed("未配置企业微信机器人地址（PUSH_WECOM_WEBHOOK_URL）。");
        }
        Map<String, Object> body = Map.of(
            "msgtype", "text",
            "text", Map.of("content", "【班级人员信息管理系统】" + task.title() + "\n" + task.content()));
        try {
            Map<String, Object> response = client.post()
                .uri(webhookUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
            Object code = response == null ? null : response.get("errcode");
            if (code == null) {
                return SendResult.unknown("渠道没有返回 errcode，无法确认是否受理。");
            }
            if ("0".equals(String.valueOf(code))) {
                return SendResult.accepted("wecom-" + task.id());
            }
            Object message = response.getOrDefault("errmsg", "渠道返回错误");
            return SendResult.failed("渠道拒绝受理：" + message);
        } catch (RestClientResponseException rejected) {
            return SendResult.failed("渠道 HTTP " + rejected.getStatusCode().value() + "，未受理。");
        } catch (ResourceAccessException interrupted) {
            return SendResult.unknown("渠道请求超时或连接中断，发送结果未知。");
        } catch (RuntimeException unexpected) {
            return SendResult.unknown("渠道调用异常，发送结果未知。");
        }
    }
}
