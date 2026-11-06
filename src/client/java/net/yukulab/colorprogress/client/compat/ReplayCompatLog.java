package net.yukulab.colorprogress.client.compat;

import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ReplayCompatLog {
	private static final Logger LOGGER = LoggerFactory.getLogger("colorprogress/replay-compat");
	private static final AtomicBoolean WARNED = new AtomicBoolean();

	private ReplayCompatLog() {
	}

	public static void warnOnce(String message, Throwable cause) {
		if (WARNED.compareAndSet(false, true)) {
			LOGGER.warn(message, cause);
		}
	}
}
