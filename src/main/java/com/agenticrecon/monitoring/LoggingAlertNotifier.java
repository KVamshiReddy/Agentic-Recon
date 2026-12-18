package com.agenticrecon.monitoring;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Writes each alert to the application log as a warning, always on. */
@Component
@Slf4j
public class LoggingAlertNotifier implements AlertNotifier {

    @Override
    public void send(OperationsAlert alert) {
        StringBuilder text = new StringBuilder();
        text.append("ALERT ").append(alert.kind()).append(" [").append(alert.companyCode()).append("] ")
                .append(alert.summary());
        for (String line : alert.details()) {
            text.append("\n  - ").append(line);
        }
        log.warn(text.toString());
    }

}
