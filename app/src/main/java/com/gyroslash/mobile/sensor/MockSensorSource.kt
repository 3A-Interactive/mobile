package com.gyroslash.mobile.sensor

import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MockSensorSource : SensorSource {
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "mock-sensor").apply { isDaemon = true }
    }
    private var task: ScheduledFuture<*>? = null

    @Synchronized
    override fun start(onSample: (Sample) -> Unit) {
        stop()
        val startTime = SystemClock.elapsedRealtime()
        task = executor.scheduleAtFixedRate({
            val t = SystemClock.elapsedRealtime()
            val phase = (t - startTime) / 1_000.0 * 1.2
            val halfPhase = phase / 2.0
            val angularSpeed = 1.2 * cos(phase)
            onSample(
                Sample(
                    t = t,
                    q = floatArrayOf(0f, sin(halfPhase).toFloat(), 0f, cos(halfPhase).toFloat()),
                    g = floatArrayOf(0f, angularSpeed.toFloat(), 0f)
                )
            )
        }, 0, 10, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    override fun stop() {
        task?.cancel(false)
        task = null
    }
}
