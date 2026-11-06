package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class ReplayRegistrySyncBarrierTest {
    private val timeout = Duration.ofSeconds(2)

    @Test
    fun senderWaitsUntilClientTaskFinishesAndSeesItsWrites() {
        val queue = ArrayBlockingQueue<Runnable>(1)
        var registryId = -1
        val sender = CompletableFuture.runAsync {
            ReplayRegistrySyncBarrier.run({ queue.add(it) }, false, { registryId = 824 }, timeout)
            assertEquals(824, registryId)
        }
        val clientTask = queue.poll(2, TimeUnit.SECONDS)!!
        assertFalse(sender.isDone)
        assertEquals(-1, registryId)
        clientTask.run()
        sender.get(2, TimeUnit.SECONDS)
    }

    @Test
    fun clientThreadRunsInlineWithoutSubmittingOrWaiting() {
        val caller = Thread.currentThread()
        var ran = false
        ReplayRegistrySyncBarrier.run({ error("must not enqueue") }, true, {
            assertSame(caller, Thread.currentThread())
            ran = true
        }, Duration.ZERO)
        assertTrue(ran)
    }

    @Test
    fun timeoutCancelsQueuedRemapInsteadOfResumingWithStaleTables() {
        val task = AtomicReference<Runnable>()
        val applied = AtomicBoolean()
        assertThrows(TimeoutException::class.java) {
            ReplayRegistrySyncBarrier.run(task::set, false, { applied.set(true) }, Duration.ofMillis(20))
        }
        task.get().run()
        assertFalse(applied.get())
    }

    @Test
    fun interruptedWaitCancelsQueuedRemap() {
        val task = AtomicReference<Runnable>()
        val applied = AtomicBoolean()
        Thread.currentThread().interrupt()
        try {
            assertThrows(InterruptedException::class.java) {
                ReplayRegistrySyncBarrier.run(task::set, false, { applied.set(true) }, timeout)
            }
        } finally {
            Thread.interrupted()
        }
        task.get().run()
        assertFalse(applied.get())
    }

    @Test
    fun clientTaskFailureIsNotReportedAsSuccessfulSynchronization() {
        val failure = IllegalStateException("remap failed")
        val thrown = assertThrows(ExecutionException::class.java) {
            ReplayRegistrySyncBarrier.run(Runnable::run, false, { throw failure }, timeout)
        }
        assertSame(failure, thrown.cause)
    }

    @Test
    fun rejectedSubmissionDoesNotLeaveAnExecutableRemap() {
        val task = AtomicReference<Runnable>()
        val applied = AtomicBoolean()
        val executor = Executor {
            task.set(it)
            throw RejectedExecutionException()
        }
        assertThrows(RejectedExecutionException::class.java) {
            ReplayRegistrySyncBarrier.run(executor, false, { applied.set(true) }, timeout)
        }
        task.get().run()
        assertFalse(applied.get())
    }

    @Test
    fun timeoutDoesNotInterruptAnAlreadyRunningClientTask() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val interrupted = AtomicBoolean()
        Executors.newSingleThreadExecutor().use { client ->
            try {
                assertThrows(TimeoutException::class.java) {
                    ReplayRegistrySyncBarrier.run({ task ->
                        client.execute(task)
                        assertTrue(started.await(2, TimeUnit.SECONDS))
                    }, false, {
                        started.countDown()
                        try {
                            release.await()
                        } catch (_: InterruptedException) {
                            interrupted.set(true)
                        } finally {
                            finished.countDown()
                        }
                    }, Duration.ofMillis(100))
                }
                assertEquals(0L, started.count)
                assertFalse(interrupted.get())
            } finally {
                release.countDown()
            }
            assertTrue(finished.await(2, TimeUnit.SECONDS))
            assertFalse(interrupted.get())
        }
    }
}
