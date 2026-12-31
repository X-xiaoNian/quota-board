package com.glmquota.widget.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
 * 陀螺仪 / 重力液面与小 Q 活物物理引擎：
 *  - [tilt] ∈ [-1f, 1f]：左右倾斜归一化值（低通滤波平滑，约 ±35° 满幅，已按屏幕旋转轴重映射）；
 *  - [pitch] ∈ [-1f, 1f]：前后俯仰归一化值（驱动小 Q 视线上下看与高光轻移）；
 *  - [agitation] ∈ [0f, 1f]：瞬时晃动能量，用于动态放大波浪振幅并缓慢衰减；
 *  - [faceDown]：手机屏幕朝下倒扣时为 true（小 Q 装睡）；
 *  - [shakenEnergy] ∈ [0f, 1f]：持续晃动晕眩能量（衰减较慢，摇猛了触发小 Q 眩晕彩蛋）。
 */
@Immutable
data class FluidSensorState(
    val tilt: Float = 0f,
    val pitch: Float = 0f,
    val agitation: Float = 0f,
    val faceDown: Boolean = false,
    val shakenEnergy: Float = 0f,
)

/**
 * 监听重力/加速度传感器，驱动 Fluid Glass 液面倾斜与小 Q 活物微互动。
 * 绑定 Lifecycle ON_RESUME / ON_PAUSE：切到后台或息屏立即注销监听，零后台耗电；
 * 减少动效开启或设备无传感器时静默返回零态。
 */
@Composable
fun rememberFluidSensorState(enabled: Boolean = true): FluidSensorState {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tilt by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0f) }
    var agitation by remember { mutableFloatStateOf(0f) }
    var faceDown by remember { mutableStateOf(false) }
    var shakenEnergy by remember { mutableFloatStateOf(0f) }

    DisposableEffect(ctx, lifecycleOwner, enabled) {
        if (!enabled) {
            tilt = 0f
            pitch = 0f
            agitation = 0f
            faceDown = false
            shakenEnergy = 0f
            return@DisposableEffect onDispose {}
        }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var filteredX = 0f
        var filteredY = 0f
        var lastX = 0f
        var lastY = 0f
        var energy = 0f
        var dizzy = 0f
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val sx = event.values.getOrNull(0) ?: return
                val sy = event.values.getOrNull(1) ?: 0f
                val sz = event.values.getOrNull(2) ?: 0f

                // 按 DisplayManager 屏幕方向重映射左右/上下轴，竖屏与横屏副屏均自然贴合
                val rot = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                val (ax, ay) = when (rot) {
                    Surface.ROTATION_90 -> -sy to sx
                    Surface.ROTATION_180 -> -sx to -sy
                    Surface.ROTATION_270 -> sy to -sx
                    else -> sx to sy
                }

                filteredX = filteredX * 0.84f + ax * 0.16f
                filteredY = filteredY * 0.84f + ay * 0.16f

                val normTilt = (-filteredX / 5.6f).coerceIn(-1f, 1f)
                // 正常手持倾角约 45°（ay ≈ 6.8），以此为中心做上下视线偏移
                val normPitch = ((filteredY - 5.2f) / 4.8f).coerceIn(-1f, 1f)

                val delta = abs(filteredX - lastX) + abs(filteredY - lastY) * 0.6f
                lastX = filteredX
                lastY = filteredY
                energy = (energy * 0.90f + delta * 0.42f).coerceIn(0f, 1f)
                dizzy = if (delta > 1.35f) {
                    (dizzy + delta * 0.24f).coerceIn(0f, 1f)
                } else {
                    (dizzy * 0.965f).let { if (it < 0.02f) 0f else it }
                }
                val isDown = sz < -7.5f

                if (abs(normTilt - tilt) > 0.008f) tilt = normTilt
                if (abs(normPitch - pitch) > 0.012f) pitch = normPitch
                if (abs(energy - agitation) > 0.01f) agitation = energy
                if (isDown != faceDown) faceDown = isDown
                if (abs(dizzy - shakenEnergy) > 0.015f) shakenEnergy = dizzy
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
            pitch = 0f
            agitation = 0f
            faceDown = false
            shakenEnergy = 0f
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

    return FluidSensorState(
        tilt = tilt,
        pitch = pitch,
        agitation = agitation,
        faceDown = faceDown,
        shakenEnergy = shakenEnergy,
    )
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
