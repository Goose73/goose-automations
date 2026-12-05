package uk.goose.automations

import android.app.*
import android.app.admin.*
import android.content.*
import android.media.AudioManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.PhoneNumberUtils
import android.view.KeyEvent
import org.json.*

enum class Trigger { SMS, NOTIFICATION, CHARGING, UNPLUGGED, MANUAL, BATTERY, WIFI, BLUETOOTH, TIME, APP_OPENED, LOCATION }
enum class Match { EXACTLY, CONTAINS, STARTS_WITH, ENDS_WITH, REGEX }
enum class Action { LOCK, NOTIFY, VOLUME, PLAY_PAUSE, LAUNCH_APP, BRIGHTNESS, HOME, BACK, RECENTS }
data class Event(val kind: Trigger, val text: String = "", val source: String = "")
data class Condition(val kind: Match, val value: String) {
    private val compiledRegex by lazy { runCatching { Regex(value) }.getOrNull() }
    fun accepts(text: String): Boolean = when(kind) {
        Match.EXACTLY -> text == value
        Match.CONTAINS -> text.contains(value)
        Match.STARTS_WITH -> text.startsWith(value)
        Match.ENDS_WITH -> text.endsWith(value)
        Match.REGEX -> compiledRegex?.matches(text.take(4096)) ?: false
    }
}
data class Step(val kind: Action, val value: String = "")
data class Zone(val latitude: Double, val longitude: Double, val radius: Float) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && radius in 100f..100000f) }
    fun json() = JSONObject().put("latitude",latitude).put("longitude",longitude).put("radius",radius.toDouble())
}
data class Rule(val id: String, val name: String, val enabled: Boolean, val triggers: List<Trigger>, val trusted: List<String>, val conditions: List<Condition>, val actions: List<Step>, val zone: Zone? = null, val trustedApps: List<String> = emptyList()) {
    fun matches(event: Event): Boolean {
        if (!enabled || event.kind !in triggers) return false
        if (event.kind == Trigger.SMS && !trusted.any { sameSender(it, event.source) }) return false
        if (event.kind == Trigger.NOTIFICATION && event.source !in trustedApps) return false
        return conditions.all { it.accepts(event.text) }
    }
    fun json(): JSONObject = JSONObject().put("id",id).put("name",name).put("enabled",enabled)
        .put("triggers",JSONArray(triggers.map { it.name })).put("trusted",JSONArray(trusted)).put("trustedApps",JSONArray(trustedApps))
        .put("conditions",JSONArray(conditions.map { JSONObject().put("kind",it.kind.name).put("value",it.value) }))
        .put("actions",JSONArray(actions.map { JSONObject().put("kind",it.kind.name).put("value",it.value) })).put("zone",zone?.json() ?: JSONObject.NULL)
    companion object {
        fun sameSender(expected: String, actual: String): Boolean {
            val a = PhoneNumberUtils.formatNumberToE164(expected, "GB") ?: return false
            val b = PhoneNumberUtils.formatNumberToE164(actual, "GB") ?: return false
            return a == b
        }
        fun from(o: JSONObject): Rule = Rule(o.getString("id"),o.getString("name"),o.getBoolean("enabled"),
            o.getJSONArray("triggers").strings().map { Trigger.valueOf(it) }, o.getJSONArray("trusted").strings(),
            o.getJSONArray("conditions").objects().map { Condition(Match.valueOf(it.getString("kind")),it.getString("value")) },
            o.getJSONArray("actions").objects().map { Step(Action.valueOf(it.getString("kind")),it.getString("value")) },
            o.optJSONObject("zone")?.let { Zone(it.getDouble("latitude"),it.getDouble("longitude"),it.getDouble("radius").toFloat()) }, o.optJSONArray("trustedApps")?.strings() ?: emptyList())
    }
}
fun JSONArray.strings() = (0 until length()).map { getString(it) }
fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

object Store {
    private var cached: List<Rule>? = null
    private fun prefs(c: Context) = c.getSharedPreferences("goose",Context.MODE_PRIVATE)
    @Synchronized fun rules(c: Context): List<Rule> = cached ?: runCatching { JSONArray(prefs(c).getString("rules","[]")).objects().map(Rule::from) }.getOrDefault(emptyList()).also { cached=it }
    @Synchronized fun save(c: Context, rules: List<Rule>) { cached=rules.toList(); prefs(c).edit().putString("rules",JSONArray(rules.map { it.json() }).toString()).apply(); MonitorService.refreshPolling() }
    @Synchronized fun logs(c: Context): List<String> = JSONArray(prefs(c).getString("logs","[]")).strings()
    @Synchronized fun log(c: Context, message: String) { prefs(c).edit().putString("logs",JSONArray((listOf(java.text.DateFormat.getDateTimeInstance().format(java.util.Date())+" • "+message)+logs(c)).take(500)).toString()).apply() }
}
class LockAdmin: DeviceAdminReceiver()
object Engine {
    fun dispatch(c: Context, event: Event) {
        for (rule in Store.rules(c).filter { it.matches(event) }) execute(c,rule)
    }
    fun execute(c: Context, rule: Rule) {
        for (step in rule.actions) {
            val result = runCatching {
                when(step.kind) {
                    Action.LOCK -> {
                        val manager = c.getSystemService(DevicePolicyManager::class.java)
                        check(manager.isAdminActive(ComponentName(c,LockAdmin::class.java))) { "Enable device admin first" }
                        manager.lockNow()
                    }
                    Action.NOTIFY -> {
                        val manager = c.getSystemService(NotificationManager::class.java)
                        check(manager.areNotificationsEnabled()) { "Notification permission required" }
                        manager.createNotificationChannel(NotificationChannel("actions","Automation messages",NotificationManager.IMPORTANCE_DEFAULT))
                        manager.notify(rule.id.hashCode(),Notification.Builder(c,"actions").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(rule.name).setContentText(step.value).build())
                    }
                    Action.VOLUME -> {
                        val audio = c.getSystemService(AudioManager::class.java)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC,(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)*step.value.toInt().coerceIn(0,100)/100),0)
                    }
                    Action.PLAY_PAUSE -> {
                        val audio = c.getSystemService(AudioManager::class.java)
                        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                    }
                    Action.LAUNCH_APP -> {
                        val launch = c.packageManager.getLaunchIntentForPackage(step.value) ?: error("App not installed or has no launcher")
                        if(c is Activity) c.startActivity(launch)
                        else {
                            val manager=c.getSystemService(NotificationManager::class.java)
                            check(manager.areNotificationsEnabled()) { "Allow notifications to launch apps from the background" }
                            manager.createNotificationChannel(NotificationChannel("launches","App launch requests",NotificationManager.IMPORTANCE_DEFAULT))
                            val tap=PendingIntent.getActivity(c,(rule.id+step.value).hashCode(),launch,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                            manager.notify((rule.id+step.value).hashCode(),Notification.Builder(c,"launches").setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Open app").setContentText(step.value).setContentIntent(tap).setAutoCancel(true).build())
                        }
                    }
                    Action.BRIGHTNESS -> {
                        check(android.provider.Settings.System.canWrite(c)) { "Grant modify system settings permission first" }
                        val level=step.value.toInt().coerceIn(0,100)*255/100
                        check(android.provider.Settings.System.putInt(c.contentResolver,android.provider.Settings.System.SCREEN_BRIGHTNESS,level)) { "Brightness update rejected" }
                    }
                    Action.HOME, Action.BACK, Action.RECENTS -> {
                        check(Trigger.SMS !in rule.triggers && Trigger.NOTIFICATION !in rule.triggers) { "Navigation actions require local triggers" }
                        val service=NavigationService.active ?: error("Enable Goose navigation accessibility service")
                        val key=when(step.kind) {
                            Action.HOME -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                            Action.BACK -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                            else -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
                        }
                        check(service.performGlobalAction(key)) { "Navigation action unavailable" }
                    }
                }
            }
            Store.log(c,rule.name+" · "+step.kind+": "+(result.exceptionOrNull()?.message ?: "OK"))
        }
    }
}
class SmsReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val source = parts.firstOrNull()?.originatingAddress ?: return
        if (parts.any { it.originatingAddress != source }) return
        Engine.dispatch(context,Event(Trigger.SMS,parts.joinToString("") { it.messageBody.orEmpty() },source))
    }
}
class ChargeReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if (MonitorService.running) return
        when(intent.action) {
            Intent.ACTION_POWER_CONNECTED -> Engine.dispatch(context,Event(Trigger.CHARGING))
            Intent.ACTION_POWER_DISCONNECTED -> Engine.dispatch(context,Event(Trigger.UNPLUGGED))
        }
    }
}
class NoticeListener: NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val text = sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        Engine.dispatch(this,Event(Trigger.NOTIFICATION,text,sbn.packageName))
    }
}
