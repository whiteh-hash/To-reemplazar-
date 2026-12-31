package com.example.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class SensorSnapshot(
    val azimuthDeg: Float = 0f,
    val cardinal: String = "N",
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val steps: Int = 0,
    val torchOn: Boolean = false,
    val hasCompass: Boolean = false,
    val hasStepCounter: Boolean = false,
    val active: Boolean = false
)

class DeviceSensorsEngine(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val accelValues = FloatArray(3)
    private val magnetValues = FloatArray(3)
    private var hasAccel = false
    private var hasMagnet = false
    private var lastShakeAt = 0L
    private var shakeListenerActive = false
    private var uiSensorsActive = false
    private var onShakeCallback: (() -> Unit)? = null

    private val _state = MutableStateFlow(
        SensorSnapshot(
            hasCompass = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null &&
                sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null,
            hasStepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        )
    )
    val state: StateFlow<SensorSnapshot> = _state.asStateFlow()

    fun setTorch(enabled: Boolean): Result<String> {
        return runCatching {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return Result.failure(IllegalStateException("Linterna no disponible en este equipo."))
            cameraManager.setTorchMode(cameraId, enabled)
            _state.value = _state.value.copy(torchOn = enabled)
            if (enabled) "Linterna encendida, jefe." else "Linterna apagada, jefe."
        }
    }

    fun toggleTorch(): Result<String> = setTorch(!_state.value.torchOn)

    fun startUiSensors() {
        if (uiSensorsActive) return
        uiSensorsActive = true
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        _state.value = _state.value.copy(active = true)
    }

    fun stopUiSensors() {
        if (!uiSensorsActive) return
        uiSensorsActive = false
        if (!shakeListenerActive) {
            sensorManager.unregisterListener(this)
        }
        _state.value = _state.value.copy(active = false)
    }

    fun enableShakeDetection(onShake: () -> Unit) {
        onShakeCallback = onShake
        if (shakeListenerActive) return
        shakeListenerActive = true
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun disableShakeDetection() {
        shakeListenerActive = false
        onShakeCallback = null
        if (!uiSensorsActive) {
            sensorManager.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val e = event ?: return
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(e.values, 0, accelValues, 0, 3)
                hasAccel = true
                val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                if (shakeListenerActive && g > 21.5f) {
                    val now = System.currentTimeMillis()
                    if (now - lastShakeAt > 1800L) {
                        lastShakeAt = now
                        onShakeCallback?.invoke()
                    }
                }
                if (uiSensorsActive) {
                    val pitch = Math.toDegrees(atan2(-e.values[1].toDouble(), e.values[2].toDouble())).toFloat()
                    val roll = Math.toDegrees(atan2(e.values[0].toDouble(), sqrt((e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble()))).toFloat()
                    _state.value = _state.value.copy(pitchDeg = pitch, rollDeg = roll)
                    updateOrientationIfReady()
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(e.values, 0, magnetValues, 0, 3)
                hasMagnet = true
                if (uiSensorsActive) updateOrientationIfReady()
            }
            Sensor.TYPE_STEP_COUNTER -> {
                _state.value = _state.value.copy(steps = e.values[0].toInt())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun updateOrientationIfReady() {
        if (!hasAccel || !hasMagnet) return
        val r = FloatArray(9)
        val i = FloatArray(9)
        if (SensorManager.getRotationMatrix(r, i, accelValues, magnetValues)) {
            val orientation = FloatArray(3)
            SensorManager.getOrientation(r, orientation)
            val deg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
            val prev = _state.value.azimuthDeg
            if (abs(deg - prev) >= 1.2f || prev == 0f) {
                _state.value = _state.value.copy(
                    azimuthDeg = deg,
                    cardinal = degToCardinal(deg)
                )
            }
        }
    }

    private fun degToCardinal(deg: Float): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val idx = (((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        return dirs[idx]
    }
}
