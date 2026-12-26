package com.example.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

data class DeviceTelemetry(
    val deviceModel: String,
    val androidVersion: String,
    val sdkLevel: Int,
    val cpuCores: Int,
    val cpuLoadPercent: Int?, // null when SELinux restricts /proc/stat on modern Android
    val ramUsedBytes: Long,
    val ramTotalBytes: Long,
    val ramAvailableBytes: Long,
    val storageUsedBytes: Long,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val jvmHeapUsedBytes: Long,
    val jvmHeapMaxBytes: Long,
    val batteryPercent: Int,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val networkType: String,
    val isOnline: Boolean,
    val localIpv4: String,
    val allInterfaces: List<NetworkInterfaceInfo>,
    val uptimeMs: Long
) {
    val ramUsedFraction: Float get() = if (ramTotalBytes > 0) (ramUsedBytes.toFloat() / ramTotalBytes).coerceIn(0f, 1f) else 0f
    val storageUsedFraction: Float get() = if (storageTotalBytes > 0) (storageUsedBytes.toFloat() / storageTotalBytes).coerceIn(0f, 1f) else 0f
}

data class NetworkInterfaceInfo(
    val name: String,
    val ipv4: String?,
    val ipv6: String?,
    val isUp: Boolean,
    val isLoopback: Boolean
)

class DeviceTelemetryProvider(private val context: Context) {
    private var prevIdle: Long = -1L
    private var prevTotal: Long = -1L

    fun snapshot(): DeviceTelemetry {
        // Real RAM via ActivityManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val ramTotal = memInfo.totalMem.coerceAtLeast(1L)
        val ramAvail = memInfo.availMem.coerceAtLeast(0L)
        val ramUsed = (ramTotal - ramAvail).coerceAtLeast(0L)

        // Real internal storage via StatFs
        val stat = StatFs(Environment.getDataDirectory().path)
        val storageTotal = stat.totalBytes
        val storageFree = stat.availableBytes
        val storageUsed = (storageTotal - storageFree).coerceAtLeast(0L)

        // Real JVM heap
        val rt = Runtime.getRuntime()
        val heapMax = rt.maxMemory()
        val heapUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)

        // Real Battery via sticky intent
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        // Real network state
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val isOnline = caps != null && (
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            )
        val networkType = when {
            caps == null -> "OFFLINE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN / TUNNEL"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            else -> "CONNECTED"
        }

        val interfaces = collectInterfaces()
        val primaryIp = interfaces.firstOrNull { !it.isLoopback && it.isUp && !it.ipv4.isNullOrBlank() }?.ipv4 ?: "127.0.0.1"

        return DeviceTelemetry(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkLevel = Build.VERSION.SDK_INT,
            cpuCores = rt.availableProcessors(),
            cpuLoadPercent = readCpuLoadOrNull(),
            ramUsedBytes = ramUsed,
            ramTotalBytes = ramTotal,
            ramAvailableBytes = ramAvail,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            storageFreeBytes = storageFree,
            jvmHeapUsedBytes = heapUsed,
            jvmHeapMaxBytes = heapMax,
            batteryPercent = batteryPct,
            batteryTempC = tempTenths / 10f,
            isCharging = charging,
            networkType = networkType,
            isOnline = isOnline,
            localIpv4 = primaryIp,
            allInterfaces = interfaces,
            uptimeMs = SystemClock.elapsedRealtime()
        )
    }

    private fun readCpuLoadOrNull(): Int? {
        return try {
            val file = File("/proc/stat")
            if (!file.canRead()) return null
            val firstLine = file.useLines { it.firstOrNull() } ?: return null
            if (!firstLine.startsWith("cpu ")) return null
            val parts = firstLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size < 4) return null
            val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
            val total = parts.sum()
            if (prevTotal > 0 && total > prevTotal) {
                val dTotal = total - prevTotal
                val dIdle = idle - prevIdle
                prevTotal = total
                prevIdle = idle
                (((dTotal - dIdle) * 100L) / dTotal).toInt().coerceIn(0, 100)
            } else {
                prevTotal = total
                prevIdle = idle
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun collectInterfaces(): List<NetworkInterfaceInfo> {
        return try {
            val list = mutableListOf<NetworkInterfaceInfo>()
            val en = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (en.hasMoreElements()) {
                val ni = en.nextElement()
                val addrs = ni.inetAddresses
                var v4: String? = null
                var v6: String? = null
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    when (a) {
                        is Inet4Address -> if (v4 == null) v4 = a.hostAddress
                        is Inet6Address -> if (v6 == null && !a.isLinkLocalAddress) v6 = a.hostAddress?.substringBefore("%")
                    }
                }
                if (v4 != null || v6 != null) {
                    list.add(
                        NetworkInterfaceInfo(
                            name = ni.name,
                            ipv4 = v4,
                            ipv6 = v6,
                            isUp = ni.isUp,
                            isLoopback = ni.isLoopback
                        )
                    )
                }
            }
            list.sortedBy { it.isLoopback }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var idx = 0
    while (value >= 1024.0 && idx < units.lastIndex) {
        value /= 1024.0
        idx++
    }
    return if (idx == 0) "$bytes B" else "%.1f %s".format(value, units[idx])
}

fun formatUptime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val days = totalSec / 86400
    val hrs = (totalSec % 86400) / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return when {
        days > 0 -> "${days}d ${hrs}h ${mins}m"
        hrs > 0 -> "${hrs}h ${mins}m ${secs}s"
        else -> "${mins}m ${secs}s"
    }
}
