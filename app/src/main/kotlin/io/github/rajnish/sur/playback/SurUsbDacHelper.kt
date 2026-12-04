package io.github.rajnish.sur.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper

data class SurOutputRouteInfo(
    val deviceName: String = "Phone Speaker",
    val isUsbDacConnected: Boolean = false,
    val isBitPerfectActive: Boolean = false,
    val isBluetooth: Boolean = false,
    val isWiredHeadphones: Boolean = false,
)

/**
 * Monitors active audio output hardware and enables native Android 14+ (API 34+)
 * Bit-Perfect USB DAC mixer bypass (`MIXER_BEHAVIOR_BIT_PERFECT`) whenever a USB-C
 * DAC or USB headset is connected and bit-perfect mode is enabled.
 */
class SurUsbDacHelper(
    context: Context,
    private val onRouteChanged: (SurOutputRouteInfo) -> Unit,
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    @Volatile
    private var bitPerfectRequested: Boolean = true

    @Volatile
    private var lastAppliedUsbDevice: AudioDeviceInfo? = null

    @Volatile
    var currentRoute: SurOutputRouteInfo = SurOutputRouteInfo()
        private set

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh(bitPerfectRequested)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh(bitPerfectRequested)
        }
    }

    fun start(bitPerfectEnabled: Boolean) {
        bitPerfectRequested = bitPerfectEnabled
        runCatching {
            audioManager?.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        }
        refresh(bitPerfectEnabled)
    }

    fun refresh(bitPerfectEnabled: Boolean): SurOutputRouteInfo {
        bitPerfectRequested = bitPerfectEnabled
        val am = audioManager ?: return currentRoute
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()

        val usbDac = outputs.firstOrNull { isUsbAudioDevice(it) }
        val bluetooth = outputs.firstOrNull { isBluetoothOutput(it) }
        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }

        var bitPerfectActive = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (usbDac != null && bitPerfectEnabled) {
                bitPerfectActive = applyBitPerfectMixer(am, usbDac)
                if (bitPerfectActive) lastAppliedUsbDevice = usbDac
            } else {
                clearBitPerfectMixer(am, usbDac ?: lastAppliedUsbDevice)
                if (usbDac == null) lastAppliedUsbDevice = null
            }
        }

        val info = when {
            usbDac != null -> SurOutputRouteInfo(
                deviceName = cleanDeviceName(usbDac.productName?.toString(), "USB-C DAC"),
                isUsbDacConnected = true,
                isBitPerfectActive = bitPerfectActive,
            )
            bluetooth != null -> SurOutputRouteInfo(
                deviceName = cleanDeviceName(bluetooth.productName?.toString(), "Bluetooth Audio"),
                isBluetooth = true,
            )
            wired != null -> SurOutputRouteInfo(
                deviceName = cleanDeviceName(wired.productName?.toString(), "Wired Headphones"),
                isWiredHeadphones = true,
            )
            else -> SurOutputRouteInfo(
                deviceName = "Phone Speaker",
            )
        }

        currentRoute = info
        onRouteChanged(info)
        return info
    }

    fun release() {
        val am = audioManager ?: return
        runCatching { am.unregisterAudioDeviceCallback(deviceCallback) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            clearBitPerfectMixer(am, lastAppliedUsbDevice)
        }
        lastAppliedUsbDevice = null
    }

    private fun isUsbAudioDevice(info: AudioDeviceInfo): Boolean {
        return info.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            info.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            info.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

    private fun isBluetoothOutput(info: AudioDeviceInfo): Boolean {
        if (info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET || info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        return false
    }

    private fun cleanDeviceName(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed.equals("Android", ignoreCase = true) || trimmed.length > 32) {
            return fallback
        }
        return trimmed
    }

    private fun applyBitPerfectMixer(am: AudioManager, usbDevice: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return try {
            val supported = am.getSupportedMixerAttributes(usbDevice)
            // Prefer highest sample rate / float or 24-bit bit-perfect mixer attribute supported by this DAC
            val bitPerfectAttr = supported
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
                .maxByOrNull { it.format.sampleRate }
                ?: return false
            am.setPreferredMixerAttributes(mediaAttributes, usbDevice, bitPerfectAttr)
        } catch (_: Throwable) {
            false
        }
    }

    private fun clearBitPerfectMixer(am: AudioManager, usbDevice: AudioDeviceInfo?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || usbDevice == null) return
        runCatching { am.clearPreferredMixerAttributes(mediaAttributes, usbDevice) }
    }
}
