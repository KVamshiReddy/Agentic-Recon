package com.agenticrecon.monitoring;

/**
 * Where alerts go. Every bean implementing this receives every alert, so a
 * Slack or e-mail notifier is one more class next to {@link LoggingAlertNotifier}.
 *
 * Called on the monitor's thread: keep it quick, and never throw for a
 * delivery problem (log it instead), or the other notifiers miss the alert.
 */
public interface AlertNotifier {

    void send(OperationsAlert alert);

}
