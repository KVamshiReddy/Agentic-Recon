package com.agenticrecon.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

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
    private final List<String> missing = new ArrayList<>();

    public InviteMailer(JavaMailSender mailSender,
                        @Value("${spring.mail.host:}") String host,
                        @Value("${app.mail.from:}") String from,
                        @Value("${app.public-url:}") String publicUrl) {
        this.mailSender = mailSender;
        this.from = from.trim();
        this.publicUrl = publicUrl.trim().replaceAll("/+$", "");
        if (host.isBlank()) {
            missing.add("MAIL_HOST");
        }
        if (this.from.isEmpty()) {
            missing.add("MAIL_FROM");
        }
        if (this.publicUrl.isEmpty()) {
            missing.add("APP_URL");
        }
        if (!host.isBlank() && !missing.isEmpty()) {
            log.warn("MAIL_HOST is set but {} is not, so nothing is emailed", String.join(" and ", missing));
        }
    }

    /** The settings email still needs, empty when it works. */
    public List<String> missingSettings() {
        return List.copyOf(missing);
    }

    /** The link for a new person, or one an admin sends. Null when it went out, otherwise what to tell the admin. */
    public String sendInvite(AppUser user, String companyName, String token) {
        return send(user, "Your Agentic Recon account", """
                Hello %s,

                You have an account for %s on Agentic Recon.

                Your username: %s

                Choose your password here:
                %s/join#%s

                The link works once, for %d days. If you didn't expect this email, ignore it.
                """.formatted(user.getDisplayName(), companyName, user.getUsername(), publicUrl, token,
                UserService.INVITE_DAYS));
    }

    /** The link someone asked for on the sign-in page. */
    public void sendReset(AppUser user, String token) {
        send(user, "Choose a new Agentic Recon password", """
                Hello %s,

                Someone asked for a new password for your account, %s.

                Choose one here:
                %s/join#%s

                The link works once, for %d minutes. If it wasn't you, ignore this email: your
                password stays the same.
                """.formatted(user.getDisplayName(), user.getUsername(), publicUrl, token,
                UserService.RESET_MINUTES));
    }

    private String send(AppUser user, String subject, String text) {
        if (!missing.isEmpty()) {
            return "Email isn't set up on this server.";
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getEmail());
        message.setSubject(subject);
        message.setText(text);
        try {
            mailSender.send(message);
            return null;
        } catch (MailException e) {
            log.warn("The link for {} could not be emailed: {}", user.getUsername(), e.getMessage());
            return "The email could not be sent.";
        }
    }

}
