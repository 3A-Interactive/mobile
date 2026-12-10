package com.gyroslash.mobile.sensor

data class Sample(
    val t: Long,
    val q: FloatArray,
    val g: FloatArray
)

interface SensorSource {
    fun start(onSample: (Sample) -> Unit)
    fun stop()
}
