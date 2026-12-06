package lol.simeon.vox.server

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * The single thread every piece of voice-server state is touched on. Tests use [Inline] to run
 * everything synchronously and drive time by hand.
 */
interface VoiceExecutor {
    fun execute(task: Runnable)
    fun schedule(periodMs: Long, task: Runnable): AutoCloseable
    fun shutdown()

    /** Real thread; production default. */
    class Threaded(name: String = "vox-voice") : VoiceExecutor {
        private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, name).apply { isDaemon = true }
        }

        override fun execute(task: Runnable) {
            executor.execute(task)
        }

        override fun schedule(periodMs: Long, task: Runnable): AutoCloseable {
            val future: ScheduledFuture<*> = executor.scheduleAtFixedRate(task, periodMs, periodMs, TimeUnit.MILLISECONDS)
            return AutoCloseable { future.cancel(false) }
        }

        override fun shutdown() {
            executor.shutdownNow()
        }
    }

    /** Runs tasks immediately on the caller thread; periodic tasks are never run automatically. */
    object Inline : VoiceExecutor {
        override fun execute(task: Runnable) = task.run()
        override fun schedule(periodMs: Long, task: Runnable): AutoCloseable = AutoCloseable { }
        override fun shutdown() = Unit
    }
}
