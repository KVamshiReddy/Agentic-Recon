package com.agenticrecon.auth;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Emails a link to someone who forgot their password. Anyone can ask, so the
 * answer never tells whether the account exists: the work is done afterwards,
 * on a thread of its own, so not even the time it takes gives it away.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ForgotPasswordService {

    private final UserService userService;
    private final InviteMailer mailer;
    /** One at a time. Beyond 100 waiting, requests are dropped rather than pile up. */
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), new ThreadPoolExecutor.DiscardPolicy());

    public void request(String username) {
        worker.execute(() -> sendLink(username));
    }

    private void sendLink(String username) {
        try {
            if (!mailer.missingSettings().isEmpty()) {
                log.warn("A password link was asked for, but email isn't set up");
                return;
            }
            String token = userService.startReset(username);
            if (token != null) {
                mailer.sendReset(userService.findInvited(token), token);
            }
        } catch (RuntimeException e) {
            log.error("A password link could not be made: {}", e.toString());
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdown();
    }

}
