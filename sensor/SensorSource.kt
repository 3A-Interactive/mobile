package sensor

data class Sample(
    val t: Long,
    val q: FloatArray, // [x, y, z, w]
    val g: FloatArray  // [gx, gy, gz] rad/s
)

interface SensorSource {
    fun start(onSample: (Sample) -> Unit)
    fun stop()
}