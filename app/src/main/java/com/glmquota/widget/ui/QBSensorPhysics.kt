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
 * 离开组合时自动注销监听，不耗后台电量；减少动效开启或设备无传感器时静默返回零态。
 */
@Composable
fun rememberFluidSensorState(enabled: Boolean = true): FluidSensorState {
    val ctx = LocalContext.current
    var tilt by remember { mutableFloatStateOf(0f) }
    var agitation by remember { mutableFloatStateOf(0f) }

    DisposableEffect(ctx, enabled) {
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

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawX = event.values.getOrNull(0) ?: return
                // 一阶低通滤波，手抖不锯齿
                filteredX = filteredX * 0.84f + rawX * 0.16f
                // 重力加速度约 9.81；±5.6 m/s²（约 ±35°）映射到 [-1, 1]
                // 向左倾斜时 rawX > 0，液面左侧抬高 → 负斜率
                val normTilt = (-filteredX / 5.6f).coerceIn(-1f, 1f)
                val delta = abs(filteredX - lastX)
                lastX = filteredX
                energy = (energy * 0.90f + delta * 0.42f).coerceIn(0f, 1f)
                if (abs(normTilt - tilt) > 0.008f) tilt = normTilt
                if (abs(energy - agitation) > 0.01f) agitation = energy
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }

    return FluidSensorState(tilt = tilt, agitation = agitation)
}

/**
 * 摇一摇刷新监听器：需在 650ms 内出现 2 次 ≥2.25G 的明显晃动峰值，且带 3 秒冷却防误触。
 */
@Composable
fun ShakeRefreshEffect(
    enabled: Boolean,
    onShake: () -> Unit,
) {
    val ctx = LocalContext.current
    val currentOnShake by rememberUpdatedState(onShake)

    DisposableEffect(ctx, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose {}

        var firstSpikeAt = 0L
        var lastTriggerAt = 0L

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

        sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
}
