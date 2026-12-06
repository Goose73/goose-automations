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

enum class Trigger(val category: String) {
    SMS("Messages"), NOTIFICATION("Messages"), WHATSAPP_NOTIFICATION("Messages"),
    CHARGING("Battery"), UNPLUGGED("Battery"), BATTERY("Battery"), BATTERY_LOW("Battery"), BATTERY_OKAY("Battery"), POWER_SAVE("Battery"),
    WIFI("Connections"), BLUETOOTH("Connections"), NETWORK("Connections"), AIRPLANE_MODE("Connections"),
    SCREEN_ON("Security"), SCREEN_OFF("Security"), DEVICE_UNLOCKED("Security"),
    MANUAL("General"), TIME("General"), APP_OPENED("Apps"), LOCATION("Location")
}
enum class Match { EXACTLY, CONTAINS, STARTS_WITH, ENDS_WITH, REGEX, NOT_EQUALS, GREATER_THAN, LESS_THAN, AT_LEAST, AT_MOST }
enum class Action(val category: String) {
    LOCK("Security"), NOTIFY("Messages"), VOLUME("Sound & media"), PLAY_PAUSE("Sound & media"), LAUNCH_APP("Apps"), BRIGHTNESS("Display"), HOME("Navigation"), BACK("Navigation"), RECENTS("Navigation"),
    PLAY("Sound & media"), PAUSE("Sound & media"), NEXT_TRACK("Sound & media"), PREVIOUS_TRACK("Sound & media"), STOP_MEDIA("Sound & media"), RING_VOLUME("Sound & media"), NOTIFICATION_VOLUME("Sound & media"), VIBRATE("Sound & media"),
    AUTO_BRIGHTNESS("Display"), AUTO_ROTATE("Display"), SCREEN_TIMEOUT("Display"),
    OPEN_SETTINGS("Settings"), APP_INFO("Apps"), OPEN_URL("Apps"), OPEN_MAP("Apps"), OPEN_CAMERA("Apps"),
    DRAFT_SMS("Messages"), DRAFT_WHATSAPP("Messages"), DRAFT_EMAIL("Messages"), SHARE_TEXT("Messages"), DIAL_NUMBER("Messages"), FLASHLIGHT("Display"), SET_RINGER_MODE("Sound & media"),
    IF("Logic"), ELSE("Logic"), END_IF("Logic"), WAIT("Logic"), SET_VARIABLE("Logic"), ADD_NUMBER("Logic")
}
enum class Subject(val category: String) {
    EVENT_TEXT("General"), EVENT_SOURCE("General"), BATTERY_PERCENT("Battery"), CHARGING("Battery"), POWER_SAVE("Battery"),
    WIFI_CONNECTED("Connections"), NETWORK_CONNECTED("Connections"), AIRPLANE_MODE("Connections"), BLUETOOTH_ENABLED("Connections"),
    SCREEN_ON("Security"), DEVICE_LOCKED("Security"), SECURE_LOCK_CONFIGURED("Security"), MEDIA_VOLUME("Sound & media"), RINGER_MODE("Sound & media"), LOCAL_TIME("General"), DAY_OF_WEEK("General")
}
data class Event(val kind: Trigger, val text: String = "", val source: String = "")
data class Condition(val kind: Match, val value: String, val subject: Subject = Subject.EVENT_TEXT) {
    private val compiledRegex by lazy { runCatching { com.google.re2j.Pattern.compile(value) }.getOrNull() }
    fun accepts(text: String): Boolean = when(kind) {
        Match.EXACTLY -> text == value
        Match.CONTAINS -> text.contains(value)
        Match.STARTS_WITH -> text.startsWith(value)
        Match.ENDS_WITH -> text.endsWith(value)
        Match.REGEX -> compiledRegex?.matcher(text.take(4096))?.matches() ?: false
        Match.NOT_EQUALS -> text != value
        Match.GREATER_THAN -> compareNumber(text)?.let { it>0 } ?: false
        Match.LESS_THAN -> compareNumber(text)?.let { it<0 } ?: false
        Match.AT_LEAST -> compareNumber(text)?.let { it>=0 } ?: false
        Match.AT_MOST -> compareNumber(text)?.let { it<=0 } ?: false
    }
    private fun compareNumber(text: String): Int? { val a=text.toDoubleOrNull() ?: return null; val b=value.toDoubleOrNull() ?: return null; return if(a.isFinite() && b.isFinite()) a.compareTo(b) else null }
}
data class Step(val kind: Action, val value: String = "", val recipient: String = "")
data class Zone(val latitude: Double, val longitude: Double, val radius: Float) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && radius in 100f..100000f) }
    fun json() = JSONObject().put("latitude",latitude).put("longitude",longitude).put("radius",radius.toDouble())
}
data class Rule(val id: String, val name: String, val enabled: Boolean, val triggers: List<Trigger>, val trusted: List<String>, val conditions: List<Condition>, val actions: List<Step>, val zone: Zone? = null, val trustedApps: List<String> = emptyList()) {
    fun validationError(): String? {
        Logic.error(actions)?.let { return it }
        if(name.isBlank() || triggers.isEmpty() || actions.isEmpty()) return "Choose a name, trigger and action"
        if(Trigger.SMS in triggers && trusted.isEmpty()) return "Choose trusted SMS senders first"
        if(triggers.any { it==Trigger.NOTIFICATION || it==Trigger.WHATSAPP_NOTIFICATION } && trustedApps.isEmpty()) return "Choose trusted notification apps first"
        if(Trigger.LOCATION in triggers && zone==null) return "Configure the location zone"
        if(triggers.any { it in externalTriggers } && actions.any { it.kind in setOf(Action.HOME,Action.BACK,Action.RECENTS) }) return "Navigation requires local triggers"
        for(step in actions) {
            val valid=when(step.kind) {
                Action.VOLUME,Action.RING_VOLUME,Action.NOTIFICATION_VOLUME,Action.BRIGHTNESS -> step.value.toIntOrNull()?.let { it in 0..100 }==true
                Action.SCREEN_TIMEOUT -> step.value.toIntOrNull()?.let { it in 5..120 }==true
                Action.VIBRATE -> step.value.toIntOrNull()?.let { it in 1..5000 }==true
                Action.AUTO_BRIGHTNESS,Action.AUTO_ROTATE,Action.FLASHLIGHT -> step.value.uppercase(java.util.Locale.ROOT) in setOf("ON","OFF","TRUE","FALSE")
                Action.SET_RINGER_MODE -> step.value.uppercase(java.util.Locale.ROOT) in setOf("NORMAL","VIBRATE","SILENT")
                Action.LAUNCH_APP,Action.APP_INFO -> step.value.isNotBlank()
                Action.OPEN_URL -> step.value.startsWith("https://")
                Action.DIAL_NUMBER -> step.recipient.isNotBlank()
                else -> true
            }
            if(!valid) return "Check the value for ${step.kind.name.replace('_',' ')}"
        }
        return null
    }
    fun matches(event: Event, state: (Subject)->String? = { null }): Boolean {
        if (!enabled || (event.kind !in triggers && !(event.kind==Trigger.WHATSAPP_NOTIFICATION && Trigger.NOTIFICATION in triggers))) return false
        if (event.kind == Trigger.SMS && !trusted.any { sameSender(it, event.source) }) return false
        if (event.kind in setOf(Trigger.NOTIFICATION,Trigger.WHATSAPP_NOTIFICATION) && event.source !in trustedApps) return false
        return conditions.all { condition -> val actual=when(condition.subject) { Subject.EVENT_TEXT -> event.text; Subject.EVENT_SOURCE -> event.source; else -> state(condition.subject) }; actual!=null && condition.accepts(actual) }
    }
    fun json(): JSONObject = JSONObject().put("id",id).put("name",name).put("enabled",enabled)
        .put("triggers",JSONArray(triggers.map { it.name })).put("trusted",JSONArray(trusted)).put("trustedApps",JSONArray(trustedApps))
        .put("conditions",JSONArray(conditions.map { JSONObject().put("kind",it.kind.name).put("value",it.value).put("subject",it.subject.name) }))
        .put("actions",JSONArray(actions.map { JSONObject().put("kind",it.kind.name).put("value",it.value).put("recipient",it.recipient) })).put("zone",zone?.json() ?: JSONObject.NULL)
    companion object {
        fun sameSender(expected: String, actual: String): Boolean {
            val a = PhoneNumberUtils.formatNumberToE164(expected, "GB") ?: return false
            val b = PhoneNumberUtils.formatNumberToE164(actual, "GB") ?: return false
            return a == b
        }
        fun from(o: JSONObject): Rule = Rule(o.getString("id"),o.getString("name"),o.getBoolean("enabled"),
            o.getJSONArray("triggers").strings().map { Trigger.valueOf(it) }, o.getJSONArray("trusted").strings(),
            o.getJSONArray("conditions").objects().map { Condition(Match.valueOf(it.getString("kind")),it.getString("value"),Subject.valueOf(it.optString("subject","EVENT_TEXT"))) },
            o.getJSONArray("actions").objects().map { Step(Action.valueOf(it.getString("kind")),it.getString("value"),it.optString("recipient","")) },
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
        val state=DeviceState(c)
        for (rule in Store.rules(c).filter { it.matches(event,state::get) }) execute(c,rule,event)
    }
    private val active=mutableSetOf<String>()
    fun execute(c: Context, rule: Rule, event: Event=Event(Trigger.MANUAL)) {
        if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()) { android.os.Handler(android.os.Looper.getMainLooper()).post { execute(c,rule,event) }; return }
        val logic=runCatching { Logic(rule.actions,event) { DeviceState(c).get(it) } }.getOrElse { Store.log(c,"${rule.name}: invalid logic"); return }
        if(!active.add(rule.id)) { Store.log(c,"${rule.name}: already running"); return }
        val handler=android.os.Handler(android.os.Looper.getMainLooper())
        fun advance(context: Context) {
            try {
                while(true) {
                    val output=logic.next() ?: break
                    if(output.step!=null) executeStep(context,rule,output.step)
                    else Store.log(context,rule.name+" · "+output.description)
                    if(output.delayMs>0) { handler.postDelayed({
                        if(rule.enabled && Store.rules(context).none { it.id==rule.id && it.enabled && it==rule }) { active.remove(rule.id); Store.log(context,"${rule.name}: stopped after rule change") }
                        else advance(context.applicationContext)
                    },output.delayMs); return }
                }
            } catch(e: Exception) { Store.log(context,"${rule.name}: logic stopped") }
            active.remove(rule.id)
        }
        advance(c)
    }
    private fun executeStep(c: Context, rule: Rule, step: Step) {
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
                        manager.notify(rule.id.hashCode(),Notification.Builder(c,"actions").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(rule.name).setContentText(step.value).setVisibility(Notification.VISIBILITY_PRIVATE).build())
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
                        check(rule.triggers.none { it in externalTriggers }) { "Navigation actions require local triggers" }
                        val service=NavigationService.active ?: error("Enable Goose navigation accessibility service")
                        val key=when(step.kind) {
                            Action.HOME -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                            Action.BACK -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                            else -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
                        }
                        check(service.performGlobalAction(key)) { "Navigation action unavailable" }
                    }
                    else -> ExtraActions.execute(c,rule,step)
                }
            }
            Store.log(c,rule.name+" · "+step.kind+": "+(result.exceptionOrNull()?.message ?: "OK"))
    }
}
val externalTriggers=setOf(Trigger.SMS,Trigger.NOTIFICATION,Trigger.WHATSAPP_NOTIFICATION)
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
        val kind=if(sbn.packageName in setOf("com.whatsapp","com.whatsapp.w4b")) Trigger.WHATSAPP_NOTIFICATION else Trigger.NOTIFICATION
        Engine.dispatch(this,Event(kind,text,sbn.packageName))
    }
}
