package com.agenticrecon.monitoring;

/**
 * Where alerts go. Every bean implementing this receives every alert, so a
 * Slack or e-mail notifier is one more class next to {@link LoggingAlertNotifier}.
 *
 * Called on the monitor's thread, so keep it quick: use short timeouts.
 *
 * Throw when the alert could not be delivered. The other notifiers still get
 * it, and the next check sends it again to all of them, so one that works may
 * see the same alert more than once while another is down.
 */
public interface AlertNotifier {

    void send(OperationsAlert alert);

}
