package net.yukulab.colorprogress.client.compat;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Keeps registry writes on the client thread, without an unbounded sender-thread wait. */
public final class ReplayRegistrySyncBarrier {
	private ReplayRegistrySyncBarrier() {
	}

	public static void run(Executor client, boolean onClientThread, Runnable apply, Duration timeout)
		throws InterruptedException, ExecutionException, TimeoutException {
		if (onClientThread) {
			apply.run();
			return;
		}

		FutureTask<Void> completion = new FutureTask<>(apply, null);
		try {
			client.execute(completion);
			completion.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
		} finally {
			// A timed-out/interrupting seek must not leave a queued remap for a later replay.
			// Never interrupt a remap that is already running on the render thread.
			completion.cancel(false);
		}
	}
}
