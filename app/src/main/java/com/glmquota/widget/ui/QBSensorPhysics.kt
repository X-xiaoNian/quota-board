package com.glmquota.widget.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 陀螺仪 / 重力液面物理引擎：
 *  - [tilt] ∈ [-1f, 1f]：左右倾斜归一化值（低通滤波平滑，约 ±35° 满幅）；
 *  - [agitation] ∈ [0f, 1f]：瞬时晃动能量，用于动态放大波浪振幅并缓慢衰减。
 */
@Immutable
data class FluidSensorState(
    val tilt: Float = 0f,
    val agitation: Float = 0f,
)

/**
 * 监听重力/加速度传感器，驱动 Fluid Glass 液面真实倾斜与晃动。
 * 绑定 Lifecycle ON_RESUME / ON_PAUSE：切到后台或息屏立即注销监听，零后台耗电；
 * 减少动效开启或设备无传感器时静默返回零态。
 */
@Composable
fun rememberFluidSensorState(enabled: Boolean = true): FluidSensorState {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tilt by remember { mutableFloatStateOf(0f) }
    var agitation by remember { mutableFloatStateOf(0f) }

    DisposableEffect(ctx, lifecycleOwner, enabled) {
        if (!enabled) {
            tilt = 0f
            agitation = 0f
            return@DisposableEffect onDispose {}
        }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var filteredX = 0f
        var lastX = 0f
        var energy = 0f
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawX = event.values.getOrNull(0) ?: return
                filteredX = filteredX * 0.84f + rawX * 0.16f
                val normTilt = (-filteredX / 5.6f).coerceIn(-1f, 1f)
                val delta = abs(filteredX - lastX)
                lastX = filteredX
                energy = (energy * 0.90f + delta * 0.42f).coerceIn(0f, 1f)
                if (abs(normTilt - tilt) > 0.008f) tilt = normTilt
                if (abs(energy - agitation) > 0.01f) agitation = energy
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (!registered) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }

        fun unregister() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
            tilt = 0f
            agitation = 0f
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    return FluidSensorState(tilt = tilt, agitation = agitation)
}

/**
 * 摇一摇刷新监听器：需在 650ms 内出现 2 次 ≥2.25G 的明显晃动峰值，且带 3 秒冷却防误触。
 * 绑定 Lifecycle ON_RESUME / ON_PAUSE，仅在前台可见时生效，切后台立即注销防误触与省电。
 */
@Composable
fun ShakeRefreshEffect(
    enabled: Boolean,
    onShake: () -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnShake by rememberUpdatedState(onShake)

    DisposableEffect(ctx, lifecycleOwner, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose {}

        var firstSpikeAt = 0L
        var lastTriggerAt = 0L
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0] / SensorManager.GRAVITY_EARTH
                val y = event.values[1] / SensorManager.GRAVITY_EARTH
                val z = event.values[2] / SensorManager.GRAVITY_EARTH
                val g = sqrt(x * x + y * y + z * z)
                if (g < 2.25f) return

                val now = System.currentTimeMillis()
                if (now - lastTriggerAt < 3000L) return
                if (now - firstSpikeAt in 120L..650L) {
                    lastTriggerAt = now
                    firstSpikeAt = 0L
                    currentOnShake()
                } else {
                    firstSpikeAt = now
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (!registered) {
                sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }

        fun unregister() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
}
