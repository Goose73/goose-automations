package uk.goose.automations

import android.app.KeyguardManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.*

/** Read state only when a rule actually uses the corresponding condition. */
class DeviceState(private val c: Context) {
    private val memo=mutableMapOf<Subject,String?>()
    private val battery by lazy { c.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    private val network by lazy { c.getSystemService(ConnectivityManager::class.java).let { it.getNetworkCapabilities(it.activeNetwork) } }
    private val audio by lazy { c.getSystemService(AudioManager::class.java) }
    private val power by lazy { c.getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { c.getSystemService(KeyguardManager::class.java) }
    fun get(subject: Subject): String? {
        if(memo.containsKey(subject)) return memo[subject]
        val result=runCatching { when(subject) {
            Subject.EVENT_TEXT, Subject.EVENT_SOURCE -> null
            Subject.BATTERY_PERCENT -> battery?.let { val n=it.getIntExtra(BatteryManager.EXTRA_LEVEL,-1); val d=it.getIntExtra(BatteryManager.EXTRA_SCALE,-1); if(n>=0 && d>0) (n*100/d).toString() else null }
            Subject.CHARGING -> battery?.let { (it.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0).toString() }
            Subject.POWER_SAVE -> power.isPowerSaveMode.toString()
            Subject.WIFI_CONNECTED -> (network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true).toString()
            Subject.NETWORK_CONNECTED -> (network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)==true).toString()
            Subject.AIRPLANE_MODE -> (Settings.Global.getInt(c.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)!=0).toString()
            Subject.BLUETOOTH_ENABLED -> c.getSystemService(BluetoothManager::class.java).adapter?.isEnabled?.toString()
            Subject.SCREEN_ON -> power.isInteractive.toString()
            Subject.DEVICE_LOCKED -> keyguard.isDeviceLocked.toString()
            Subject.SECURE_LOCK_CONFIGURED -> keyguard.isDeviceSecure.toString()
            Subject.MEDIA_VOLUME -> (audio.getStreamVolume(AudioManager.STREAM_MUSIC)*100/audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)).toString()
            Subject.RINGER_MODE -> when(audio.ringerMode) { AudioManager.RINGER_MODE_NORMAL -> "NORMAL"; AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"; else -> "SILENT" }
            Subject.LOCAL_TIME -> SimpleDateFormat("HH:mm",Locale.UK).format(Date())
            Subject.DAY_OF_WEEK -> SimpleDateFormat("EEEE",Locale.UK).format(Date()).uppercase(Locale.UK)
        } }.getOrNull()
        memo[subject]=result
        return result
    }
}
