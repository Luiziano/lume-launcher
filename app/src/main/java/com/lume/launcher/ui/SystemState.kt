package com.lume.launcher.ui

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

// Estado do celular ao vivo para os widgets. Tudo é lido no aparelho, nada sai dele.

data class BatteryInfo(val level: Int, val charging: Boolean)

@Composable
fun rememberBattery(): BatteryInfo {
    val ctx = LocalContext.current
    fun parse(i: Intent?): BatteryInfo {
        if (i == null) return BatteryInfo(-1, false)
        val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return BatteryInfo(if (lv < 0) -1 else lv * 100 / sc, st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
    }
    var s by remember { mutableStateOf(parse(ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { s = parse(i) } }
        ContextCompat.registerReceiver(ctx, r, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        onDispose { runCatching { ctx.unregisterReceiver(r) } }
    }
    return s
}

/** level: 0 a 4. */
data class WifiState(val enabled: Boolean, val connected: Boolean, val level: Int, val name: String?)

private fun rssiLevel(rssi: Int) = when {
    rssi >= -55 -> 4; rssi >= -66 -> 3; rssi >= -77 -> 2; rssi >= -88 -> 1; else -> 0
}

@Composable
fun rememberWifi(): WifiState {
    val ctx = LocalContext.current
    val cm = remember { ctx.getSystemService(ConnectivityManager::class.java) }
    val wm = remember { ctx.applicationContext.getSystemService(WifiManager::class.java) }
    var s by remember { mutableStateOf(WifiState(runCatching { wm.isWifiEnabled }.getOrDefault(false), false, 0, null)) }
    DisposableEffect(Unit) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) {
                val rssi = if (Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                val ssid = if (Build.VERSION.SDK_INT >= 29) (caps.transportInfo as? android.net.wifi.WifiInfo)?.ssid else null
                val name = ssid?.trim('"')?.takeIf { it.isNotBlank() && !it.contains("unknown ssid") }
                s = s.copy(connected = true, enabled = true, level = if (rssi == Int.MIN_VALUE) 3 else rssiLevel(rssi), name = name)
            }
            override fun onLost(n: Network) { s = s.copy(connected = false, level = 0, name = null) }
        }
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        runCatching { cm.registerNetworkCallback(req, cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    LaunchedEffect(Unit) {
        while (true) { s = s.copy(enabled = runCatching { wm.isWifiEnabled }.getOrDefault(s.enabled)); delay(4_000) }
    }
    return s
}

/** level: 0 a 4, ou -1 sem chip/sem serviço. */
data class SignalState(val level: Int, val operator: String, val airplane: Boolean)

@Composable
fun rememberSignal(): SignalState {
    val ctx = LocalContext.current
    val tm = remember { ctx.getSystemService(TelephonyManager::class.java) }
    var s by remember { mutableStateOf(SignalState(-1, "", false)) }
    LaunchedEffect(Unit) {
        while (true) {
            val air = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            val lv = if (Build.VERSION.SDK_INT >= 28) runCatching { tm.signalStrength?.level }.getOrNull() ?: -1 else -1
            val op = runCatching { tm.networkOperatorName }.getOrNull().orEmpty()
            val hasSim = runCatching { tm.simState == TelephonyManager.SIM_STATE_READY }.getOrDefault(false)
            s = SignalState(if (air || !hasSim) -1 else lv, op, air)
            delay(5_000)
        }
    }
    return s
}

data class StorageState(val usedGb: Float, val totalGb: Float)

@Composable
fun rememberStorage(): StorageState {
    var s by remember { mutableStateOf(StorageState(0f, 0f)) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching {
                val st = StatFs(Environment.getDataDirectory().path)
                val total = st.totalBytes / 1e9f; val free = st.availableBytes / 1e9f
                s = StorageState(total - free, total)
            }
            delay(60_000)
        }
    }
    return s
}

/** Próximo alarme do despertador, em ms (null = nenhum). */
@Composable
fun rememberNextAlarm(): Long? {
    val ctx = LocalContext.current
    var t by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            t = runCatching { ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()
            delay(30_000)
        }
    }
    return t
}

/** Lanterna: estado e um jeito de ligar/desligar (null = celular sem flash). */
class Torch(val on: Boolean, val toggle: (() -> Unit)?)

@Composable
fun rememberTorch(): Torch {
    val ctx = LocalContext.current
    val cam = remember { ctx.getSystemService(CameraManager::class.java) }
    val id = remember {
        runCatching {
            cam.cameraIdList.firstOrNull { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
    }
    var on by remember { mutableStateOf(false) }
    DisposableEffect(id) {
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) on = enabled }
        }
        runCatching { cam.registerTorchCallback(cb, null) }
        onDispose { runCatching { cam.unregisterTorchCallback(cb) } }
    }
    return Torch(on, id?.let { cid -> { runCatching { cam.setTorchMode(cid, !on) } } })
}
