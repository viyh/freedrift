package io.github.viyh.freedrift.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat

/** A headphone-style output (wired, USB, Bluetooth, hearing aid), as far as Android identifies it. */
data class OutputDevice(val type: Int, val name: String, val address: String) {

    val key: String get() = "$type|$name|$address"

    val label: String get() = "${name.ifBlank { "headphones" }} (${kind()})"

    /** Same physical device, allowing for Bluetooth earbuds coming back under another profile. */
    fun sameAs(other: OutputDevice): Boolean =
        (address.isNotBlank() && address == other.address) ||
            (name.isNotBlank() && name == other.name) ||
            (name.isBlank() && other.name.isBlank() && type == other.type)

    private fun kind(): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
        AudioDeviceInfo.TYPE_HEARING_AID -> "hearing aid"
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
        else -> "wired"
    }

    companion object {
        fun from(info: AudioDeviceInfo) = OutputDevice(
            type = info.type,
            name = info.productName?.toString().orEmpty(),
            address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.address.orEmpty() else "",
        )
    }
}

/**
 * Watches headphone-style outputs coming and going, plus the system's "audio becoming
 * noisy" broadcast, which fires just before audio would fall back to the phone speaker.
 * All callbacks arrive on the main thread.
 */
class OutputDeviceMonitor(
    private val context: Context,
    private val onBecomingNoisy: () -> Unit,
    private val onConnected: (OutputDevice) -> Unit,
    private val onDisconnected: (OutputDevice) -> Unit,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Keys of connected outputs. Registering the callback replays these, so they aren't news. */
    private val connected = mutableSetOf<String>()
    private var lastRemoved: OutputDevice? = null
    private var lastRemovedAt = 0L

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onBecomingNoisy()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            headphones(addedDevices ?: return)
                .filter { connected.add(it.key) }
                .forEach(onConnected)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            headphones(removedDevices ?: return)
                .filter { connected.remove(it.key) }
                .forEach { d ->
                    lastRemoved = d
                    lastRemovedAt = SystemClock.elapsedRealtime()
                    onDisconnected(d)
                }
        }
    }

    fun start() {
        headphones(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).forEach { connected += it.key }
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun stop() {
        runCatching { context.unregisterReceiver(noisyReceiver) }
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
    }

    /** The output that disconnected within the last [withinMs], if any. */
    fun recentlyRemoved(withinMs: Long): OutputDevice? =
        lastRemoved?.takeIf { SystemClock.elapsedRealtime() - lastRemovedAt <= withinMs }

    fun isConnected(device: OutputDevice): Boolean =
        headphones(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)).any { it.sameAs(device) }

    /**
     * Whether media currently plays through headphones, or null where the platform can't
     * say (before Android 13).
     */
    fun mediaRoutedToHeadphones(): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            audioManager.getAudioDevicesForAttributes(MEDIA_ATTRIBUTES).any { it.type in HEADPHONE_TYPES }
        }.getOrNull()
    }

    private fun headphones(devices: Array<out AudioDeviceInfo>): List<OutputDevice> =
        devices.filter { it.isSink && it.type in HEADPHONE_TYPES }.map(OutputDevice::from)

    private companion object {
        val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )

        val MEDIA_ATTRIBUTES: android.media.AudioAttributes = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
