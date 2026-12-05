package uk.goose.automations

import android.app.*
import android.content.*
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent

/** Fixed Android APIs only. Drafts open a user-visible app; they never send messages. */
object ExtraActions {
    private val settingsPages=mapOf(
        "WIFI" to Settings.ACTION_WIFI_SETTINGS, "BLUETOOTH" to Settings.ACTION_BLUETOOTH_SETTINGS,
        "SOUND" to Settings.ACTION_SOUND_SETTINGS, "DISPLAY" to Settings.ACTION_DISPLAY_SETTINGS,
        "BATTERY" to Settings.ACTION_BATTERY_SAVER_SETTINGS, "SECURITY" to Settings.ACTION_SECURITY_SETTINGS,
        "ACCESSIBILITY" to Settings.ACTION_ACCESSIBILITY_SETTINGS, "LOCATION" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        "AIRPLANE" to Settings.ACTION_AIRPLANE_MODE_SETTINGS, "APPS" to Settings.ACTION_APPLICATION_SETTINGS,
        "NETWORK" to Settings.ACTION_WIRELESS_SETTINGS, "DND" to Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
        "NOTIFICATIONS" to Settings.ACTION_APP_NOTIFICATION_SETTINGS)

    private fun open(c: Context, rule: Rule, step: Step, intent: Intent) {
        if(c is Activity) { c.startActivity(intent); return }
        val manager=c.getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled()) { "Allow notifications for app handoffs" }
        manager.createNotificationChannel(NotificationChannel("handoff","Tap to continue",NotificationManager.IMPORTANCE_DEFAULT))
        val id=(rule.id+step.kind.name+step.value+step.recipient).hashCode()
        val tap=PendingIntent.getActivity(c,id,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(id,Notification.Builder(c,"handoff").setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(rule.name).setContentText("Tap to continue: ${step.kind.name.replace('_',' ')}")
            .setContentIntent(tap).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build())
    }
    private fun switch(value: String): Boolean = when(value.uppercase(java.util.Locale.ROOT)) { "ON","TRUE" -> true; "OFF","FALSE" -> false; else -> error("Choose ON or OFF") }
    private fun percent(value: String): Int = value.toInt().also { require(it in 0..100) }
    private fun setting(c: Context,key: String,value: Int) {
        check(Settings.System.canWrite(c)) { "Grant modify system settings permission first" }
        check(Settings.System.putInt(c.contentResolver,key,value)) { "Setting rejected" }
    }
    private fun media(c: Context,key: Int) {
        val audio=c.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,key)); audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP,key))
    }
    fun execute(c: Context,rule: Rule,step: Step) {
        when(step.kind) {
            Action.PLAY -> media(c,KeyEvent.KEYCODE_MEDIA_PLAY)
            Action.PAUSE -> media(c,KeyEvent.KEYCODE_MEDIA_PAUSE)
            Action.NEXT_TRACK -> media(c,KeyEvent.KEYCODE_MEDIA_NEXT)
            Action.PREVIOUS_TRACK -> media(c,KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            Action.STOP_MEDIA -> media(c,KeyEvent.KEYCODE_MEDIA_STOP)
            Action.RING_VOLUME,Action.NOTIFICATION_VOLUME -> {
                val audio=c.getSystemService(AudioManager::class.java)
                val stream=if(step.kind==Action.RING_VOLUME) AudioManager.STREAM_RING else AudioManager.STREAM_NOTIFICATION
                audio.setStreamVolume(stream,audio.getStreamMaxVolume(stream)*percent(step.value)/100,0)
            }
            Action.SET_RINGER_MODE -> {
                val audio=c.getSystemService(AudioManager::class.java)
                audio.ringerMode=when(step.value.uppercase(java.util.Locale.ROOT)) { "NORMAL" -> AudioManager.RINGER_MODE_NORMAL; "VIBRATE" -> AudioManager.RINGER_MODE_VIBRATE; "SILENT" -> AudioManager.RINGER_MODE_SILENT; else -> error("Choose NORMAL, VIBRATE or SILENT") }
            }
            Action.FLASHLIGHT -> {
                check(c.checkSelfPermission(android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED) { "Grant camera permission for flashlight first" }
                val camera=c.getSystemService(android.hardware.camera2.CameraManager::class.java)
                val id=camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)==true } ?: error("No flashlight available")
                camera.setTorchMode(id,switch(step.value))
            }
            Action.VIBRATE -> {
                val ms=step.value.toLong().also { require(it in 1..5000) { "Vibration must be 1–5000 ms" } }
                val vibrator=if(Build.VERSION.SDK_INT>=31) c.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
                vibrator.vibrate(VibrationEffect.createOneShot(ms,VibrationEffect.DEFAULT_AMPLITUDE))
            }
            Action.AUTO_BRIGHTNESS -> setting(c,Settings.System.SCREEN_BRIGHTNESS_MODE,if(switch(step.value)) 1 else 0)
            Action.AUTO_ROTATE -> setting(c,Settings.System.ACCELEROMETER_ROTATION,if(switch(step.value)) 1 else 0)
            Action.SCREEN_TIMEOUT -> { val seconds=step.value.toInt().also { require(it in 5..120) }; setting(c,Settings.System.SCREEN_OFF_TIMEOUT,seconds*1000) }
            Action.OPEN_SETTINGS -> {
                val action=settingsPages[step.value.uppercase(java.util.Locale.ROOT)] ?: error("Unknown settings page")
                val intent=Intent(action)
                if(action==Settings.ACTION_APP_NOTIFICATION_SETTINGS) intent.putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName)
                open(c,rule,step,intent)
            }
            Action.APP_INFO -> open(c,rule,step,Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",step.value,null)))
            Action.OPEN_URL -> { val uri=Uri.parse(step.value); require(uri.scheme=="https" && !uri.host.isNullOrBlank()); open(c,rule,step,Intent(Intent.ACTION_VIEW,uri)) }
            Action.OPEN_MAP -> open(c,rule,step,Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(step.value))))
            Action.OPEN_CAMERA -> open(c,rule,step,Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            Action.DRAFT_SMS -> open(c,rule,step,Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",step.recipient,null)).putExtra("sms_body",step.value))
            Action.DRAFT_EMAIL -> open(c,rule,step,Intent(Intent.ACTION_SENDTO,Uri.fromParts("mailto",step.recipient,null)).putExtra(Intent.EXTRA_TEXT,step.value))
            Action.DRAFT_WHATSAPP -> {
                // Explicit share into WhatsApp; its own UI controls contact selection and sending.
                val app=if(step.recipient=="BUSINESS") "com.whatsapp.w4b" else "com.whatsapp"
                open(c,rule,step,Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(app).putExtra(Intent.EXTRA_TEXT,step.value))
            }
            Action.SHARE_TEXT -> open(c,rule,step,Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,step.value),"Share text"))
            Action.DIAL_NUMBER -> open(c,rule,step,Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",step.recipient,null)))
            else -> error("Unsupported action")
        }
    }
}
