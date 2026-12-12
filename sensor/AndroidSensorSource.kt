package sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock

class AndroidSensorSource(context: Context) : SensorSource, SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val gameRotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    private val gyroSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var onSampleCallback: ((Sample) -> Unit)? = null
    private var isRunning = false

    private val tempQuatWXYZ = FloatArray(4)
    private var lastQ: FloatArray? = null
    private var lastG: FloatArray? = null

    private val samplingPeriodUs = 10_000 // ~100 Hz

    override fun start(onSample: (Sample) -> Unit) {
        if (isRunning) return

        onSampleCallback = onSample
        lastQ = null
        lastG = null

        gameRotationSensor?.let {
            sensorManager.registerListener(this, it, samplingPeriodUs)
        }
        gyroSensor?.let {
            sensorManager.registerListener(this, it, samplingPeriodUs)
        }
        isRunning = true
    }

    override fun stop() {
        if (!isRunning) return

        sensorManager.unregisterListener(this)
        onSampleCallback = null
        isRunning = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                // Android [w, x, y, z] verir -> biz [x, y, z, w] sırasına çeviriyoruz
                SensorManager.getQuaternionFromVector(tempQuatWXYZ, event.values)
                lastQ = floatArrayOf(
                    tempQuatWXYZ[1],
                    tempQuatWXYZ[2],
                    tempQuatWXYZ[3],
                    tempQuatWXYZ[0]
                )
            }
            Sensor.TYPE_GYROSCOPE -> {
                // rad/s cinsinden [gx, gy, gz]
                lastG = floatArrayOf(
                    event.values[0],
                    event.values[1],
                    event.values[2]
                )
                return
            }
            else -> return
        }

        val q = lastQ ?: return
        val g = lastG ?: return

        val sample = Sample(
            t = SystemClock.elapsedRealtime(),
            q = q.copyOf(),
            g = g.copyOf()
        )
        onSampleCallback?.invoke(sample)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Şu an işlem gerekmiyor
    }
}