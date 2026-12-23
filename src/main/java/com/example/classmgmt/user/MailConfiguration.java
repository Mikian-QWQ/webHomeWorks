package com.example.classmgmt.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration(proxyBeanMethods = false)
class MailConfiguration {
    @Bean
    JavaMailSenderImpl qqMailSender(@Value("${QQ_MAIL_ADDRESS:}") String address,
                                    @Value("${QQ_MAIL_AUTH_CODE:}") String authCode) {
        var sender = new JavaMailSenderImpl();
        sender.setHost("smtp.qq.com");
        sender.setPort(465);
        sender.setDefaultEncoding("UTF-8");
        sender.setUsername(address);
        sender.setPassword(authCode);
        var props = sender.getJavaMailProperties();
        props.setProperty("mail.smtp.auth", "true");
        props.setProperty("mail.smtp.ssl.enable", "true");
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        props.setProperty("mail.smtp.connectiontimeout", "4000");
        props.setProperty("mail.smtp.timeout", "5000");
        props.setProperty("mail.smtp.writetimeout", "5000");
        return sender;
    }
}
