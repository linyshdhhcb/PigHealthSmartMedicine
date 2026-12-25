package com.linyi.pighealth.system.integration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Properties;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import static com.linyi.pighealth.system.exception.ApiError.*;

/** Dedicated opt-in SMTP sender for account email ownership verification. */
@Component
public class ProfileEmailGateway {
    private final boolean enabled;
    private final byte[] key;
    private final String from;
    private final JavaMailSenderImpl sender;

    public ProfileEmailGateway(
            @Value("${pighealth.email.verification-enabled:false}") boolean enabled,
            @Value("${pighealth.email.verification-secret:}") String secret,
            @Value("${pighealth.email.smtp-host:}") String host,
            @Value("${pighealth.email.smtp-port:587}") int port,
            @Value("${pighealth.email.smtp-username:}") String username,
            @Value("${pighealth.email.smtp-password:}") String password,
            @Value("${pighealth.email.smtp-from:}") String from,
            @Value("${pighealth.email.smtp-starttls:true}") boolean starttls,
            @Value("${pighealth.email.smtp-ssl:false}") boolean ssl) {
        this.enabled = enabled;
        this.key = secret.getBytes(StandardCharsets.UTF_8);
        this.from = from;
        this.sender = new JavaMailSenderImpl();
        if (!enabled) return;
        boolean local = host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1");
        if (key.length < 32 || host.isBlank() || !validEmail(from) || port < 1 || port > 65535
                || (starttls && ssl) || (!local && !starttls && !ssl)
                || (username.isBlank() != password.isBlank())) {
            throw new IllegalStateException("邮箱验证已开启，但 SMTP 或验证码密钥配置不完整");
        }
        sender.setHost(host);
        sender.setPort(port);
        sender.setDefaultEncoding("UTF-8");
        sender.setUsername(username.isBlank() ? null : username);
        sender.setPassword(password.isBlank() ? null : password);
        var properties = new Properties();
        properties.setProperty("mail.smtp.auth", Boolean.toString(!username.isBlank()));
        properties.setProperty("mail.smtp.starttls.enable", Boolean.toString(starttls));
        properties.setProperty("mail.smtp.starttls.required", Boolean.toString(starttls));
        properties.setProperty("mail.smtp.ssl.enable", Boolean.toString(ssl));
        properties.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        properties.setProperty("mail.smtp.connectiontimeout", "4000");
        properties.setProperty("mail.smtp.timeout", "4000");
        properties.setProperty("mail.smtp.writetimeout", "4000");
        sender.setJavaMailProperties(properties);
    }

    public boolean enabled() { return enabled; }

    public static String normalize(String input) {
        String value = input == null ? "" : input.strip().toLowerCase(Locale.ROOT);
        require(validEmail(value), 422, "INVALID_EMAIL");
        return value;
    }

    private static boolean validEmail(String value) {
        if (value == null || value.length() > 254 || !value.matches("[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[a-zA-Z0-9-]+(?:[.][a-zA-Z0-9-]+)+"))
            return false;
        String[] parts = value.split("@", -1);
        if (parts[0].startsWith(".") || parts[0].endsWith(".") || parts[0].contains("..")) return false;
        for (String label : parts[1].split("[.]"))
            if (label.length() > 63 || label.startsWith("-") || label.endsWith("-")) return false;
        return true;
    }

    public String digest(String value) {
        require(enabled, 403, "EMAIL_VERIFICATION_DISABLED");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("邮箱验证摘要不可用");
        }
    }

    public boolean matches(String digest, String value) {
        return digest != null && MessageDigest.isEqual(
                digest.strip().getBytes(StandardCharsets.US_ASCII),
                digest(value).getBytes(StandardCharsets.US_ASCII));
    }

    public boolean send(String email, String code) {
        require(enabled, 403, "EMAIL_VERIFICATION_DISABLED");
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(email);
            message.setSubject("牧知邮箱验证码");
            message.setText("您的牧知邮箱验证码为：" + code + "\n5 分钟内有效，仅用于验证邮箱所有权。请勿向他人透露。");
            sender.send(message);
            return true;
        } catch (MailException e) {
            // Never log SMTP payload, code, address or configuration.
            return false;
        }
    }
}
