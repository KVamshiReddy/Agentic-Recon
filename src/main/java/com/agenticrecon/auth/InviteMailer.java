package com.agenticrecon.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Emails people the link where they choose their password. Needs MAIL_HOST,
 * MAIL_FROM and APP_URL. Without them, or when sending fails, the admin is shown
 * the link instead, so an invitation never disappears silently.
 */
@Component
@Slf4j
public class InviteMailer {

    private final JavaMailSender mailSender;
    private final String from;
    private final String publicUrl;
    private final boolean ready;

    public InviteMailer(JavaMailSender mailSender,
                        @Value("${spring.mail.host:}") String host,
                        @Value("${app.mail.from:}") String from,
                        @Value("${app.public-url:}") String publicUrl) {
        this.mailSender = mailSender;
        this.from = from.trim();
        this.publicUrl = publicUrl.trim().replaceAll("/+$", "");
        this.ready = !host.isBlank() && !this.from.isEmpty() && !this.publicUrl.isEmpty();
        if (!host.isBlank() && !ready) {
            log.warn("MAIL_HOST is set but MAIL_FROM or APP_URL is not, so invitations are not emailed");
        }
    }

    /** Null when the email went out, otherwise what to tell the admin. */
    public String send(AppUser user, String companyName, String token) {
        if (!ready) {
            return "Email isn't set up on this server.";
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getEmail());
        message.setSubject("Your Agentic Recon account");
        message.setText("""
                Hello %s,

                You have an account for %s on Agentic Recon.

                Your username: %s

                Choose your password here:
                %s/join#%s

                The link works once, for %d days. If you didn't expect this email, ignore it.
                """.formatted(user.getDisplayName(), companyName, user.getUsername(), publicUrl, token,
                UserService.INVITE_DAYS));
        try {
            mailSender.send(message);
            return null;
        } catch (MailException e) {
            log.warn("The invitation for {} could not be emailed: {}", user.getUsername(), e.getMessage());
            return "The email could not be sent.";
        }
    }

}
