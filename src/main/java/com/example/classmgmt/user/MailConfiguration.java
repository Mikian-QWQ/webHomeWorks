package com.example.classmgmt.user;

import org.springframework.context.annotation.*;
import org.springframework.mail.javamail.JavaMailSenderImpl;

@Configuration(proxyBeanMethods = false)
class MailConfiguration {
    @Bean
    JavaMailSenderImpl qqMailSender() {
        var sender = new JavaMailSenderImpl();
        sender.setHost("smtp.qq.com");
        sender.setPort(465);
        sender.setDefaultEncoding("UTF-8");
        sender.setUsername(System.getenv("QQ_MAIL_ADDRESS"));
        sender.setPassword(System.getenv("QQ_MAIL_AUTH_CODE"));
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
