package com.linyi.pighealth.system.integration;

import java.util.Properties;
import java.util.UUID;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Explicit opt-in; shares deployment SMTP settings, not verification enablement or secret. */
@Component
public class ReminderEmailGateway {
    private final boolean enabled;
    private final String host, username, password, from;
    private final int port;
    private final Session session;

    public ReminderEmailGateway(
            @Value("${pighealth.reminder.email-enabled:${PIGHEALTH_REMINDER_EMAIL_ENABLED:false}}") boolean enabled,
            @Value("${pighealth.email.smtp-host:}") String host,
            @Value("${pighealth.email.smtp-port:587}") int port,
            @Value("${pighealth.email.smtp-username:}") String username,
            @Value("${pighealth.email.smtp-password:}") String password,
            @Value("${pighealth.email.smtp-from:}") String from,
            @Value("${pighealth.email.smtp-starttls:true}") boolean starttls,
            @Value("${pighealth.email.smtp-ssl:false}") boolean ssl) {
        boolean local = host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1");
        boolean valid = !host.isBlank() && port > 0 && port <= 65535
                && !(starttls && ssl) && (local || starttls || ssl)
                && username.isBlank() == password.isBlank();
        try { ProfileEmailGateway.normalize(from); } catch (RuntimeException e) { valid = false; }
        this.enabled = enabled && valid;
        this.host=host; this.port=port; this.username=username; this.password=password; this.from=from;
        var props = new Properties();
        props.setProperty("mail.smtp.auth", Boolean.toString(!username.isBlank()));
        props.setProperty("mail.smtp.starttls.enable", Boolean.toString(starttls));
        props.setProperty("mail.smtp.starttls.required", Boolean.toString(starttls));
        props.setProperty("mail.smtp.ssl.enable", Boolean.toString(ssl));
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        props.setProperty("mail.smtp.connectiontimeout", "4000");
        props.setProperty("mail.smtp.timeout", "4000");
        props.setProperty("mail.smtp.writetimeout", "4000");
        props.setProperty("mail.smtp.quitwait", "false");
        session = Session.getInstance(props);
    }

    public boolean configured() { return enabled; }

    public String send(UUID delivery, String email) {
        if (!configured()) return "UNCONFIGURED";
        if (email == null) return "STALE";
        Transport transport = null;
        boolean sending = false;
        try {
            String recipient = ProfileEmailGateway.normalize(email);
            var message = new MimeMessage(session);
            message.setFrom(new InternetAddress(from));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress(recipient));
            message.setSubject("牧知待办提醒", "UTF-8");
            message.setText("你有新的待办提醒，请登录牧知查看。", "UTF-8");
            message.saveChanges();
            message.setHeader("Message-ID", "<" + delivery + "@pighealth.invalid>");
            transport = session.getTransport("smtp");
            transport.connect(host, port, username.isBlank() ? null : username, password.isBlank() ? null : password);
            sending = true;
            transport.sendMessage(message, message.getAllRecipients());
            return null;
        } catch (AuthenticationFailedException e) {
            return "REJECTED";
        } catch (SendFailedException e) {
            // Explicit SMTP refusal with no delivery is safe to retry if temporary.
            if (e.getValidSentAddresses() != null && e.getValidSentAddresses().length > 0) return "UNKNOWN";
            for (Exception cause = e; cause != null; ) {
                int code = cause instanceof SMTPAddressFailedException a ? a.getReturnCode()
                        : cause instanceof SMTPSendFailedException s ? s.getReturnCode() : 0;
                if (code >= 400 && code < 500) return "TEMPORARY";
                if (code >= 500 && code < 600) return "REJECTED";
                cause = cause instanceof MessagingException m ? m.getNextException() : null;
            }
            return sending ? "UNKNOWN" : "NETWORK";
        } catch (Exception e) {
            // A disconnect/timeout after send began may have followed server acceptance.
            return sending ? "UNKNOWN" : "NETWORK";
        } finally {
            if (transport != null) try { transport.close(); } catch (MessagingException ignored) { }
        }
    }
}
