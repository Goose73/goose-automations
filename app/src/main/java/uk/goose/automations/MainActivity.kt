package uk.goose.automations

import android.Manifest
import android.app.*
import android.app.admin.DevicePolicyManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import java.util.UUID

class MainActivity: Activity() {
    private lateinit var root: LinearLayout
    private val accent = Color.rgb(119,231,187)
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    override fun onCreate(state: Bundle?) { super.onCreate(state); home() }
    override fun onResume() { super.onResume(); if (::root.isInitialized) home() }
    private fun page(title: String) {
        root = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(42),dp(20),dp(32)); setBackgroundColor(Color.rgb(17,23,28)) }
        setContentView(ScrollView(this).apply { isFillViewport=true; addView(root) })
        label(title,32,accent)
    }
    private fun label(text: String, size: Int = 16, color: Int = Color.WHITE, parent: LinearLayout = root) = TextView(this).apply {
        this.text=text; textSize=size.toFloat(); setTextColor(color); setPadding(0,dp(8),0,dp(8)); parent.addView(this)
    }
    private fun button(text: String, parent: LinearLayout = root, click: ()->Unit) = Button(this).apply { this.text=text; isAllCaps=false; parent.addView(this); setOnClickListener { click() } }
    private fun edit(hint: String, value: String = "", parent: LinearLayout = root) = EditText(this).apply { this.hint=hint; setText(value); parent.addView(this); setSingleLine(false) }
    private fun <T> pick(values: List<T>, current: T, parent: LinearLayout): Spinner = Spinner(this).apply {
        adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,values.map { it.toString().replace('_',' ') }); setSelection(values.indexOf(current).coerceAtLeast(0)); parent.addView(this)
    }
    private fun update(rule: Rule) { Store.save(this,Store.rules(this).filterNot { it.id==rule.id }+rule); home() }
    private fun home() {
        page("Goose Automations")
        label("Your phone. Your rules. Offline by default.",16)
        button("+ New automation") { editor(null) }
        button("Set up SMS → lock") { editor(Rule(UUID.randomUUID().toString(),"SMS lock",false,listOf(Trigger.SMS),emptyList(),listOf(Condition(Match.EXACTLY,".")),listOf(Step(Action.LOCK)))) }
        button("Permissions and battery settings") { permissions() }
        button(if(MonitorService.running) "Stop background monitor" else "Start background monitor") {
            if(MonitorService.running) stopService(Intent(this,MonitorService::class.java)) else startForegroundService(Intent(this,MonitorService::class.java))
            android.os.Handler(mainLooper).postDelayed({ home() },500)
        }
        button(if(ZoneService.running) "Stop location monitor" else "Start location monitor") {
            if(ZoneService.running) stopService(Intent(this,ZoneService::class.java))
            else if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION),4)
            else if(!getSystemService(android.location.LocationManager::class.java).isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) && !getSystemService(android.location.LocationManager::class.java).isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) Toast.makeText(this,"Enable Android location services first",Toast.LENGTH_LONG).show()
            else startForegroundService(Intent(this,ZoneService::class.java))
            android.os.Handler(mainLooper).postDelayed({ home() },500)
        }
        button("Execution history") { history() }
        button("Import / export") { transfer() }
        val rules=Store.rules(this)
        label("${rules.size} automations",22,accent)
        for (r in rules) {
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.rgb(33,43,49)) }
            root.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(10) })
            label(r.name,20,Color.WHITE,card)
            label(r.triggers.joinToString(" / ")+" → "+r.actions.joinToString(" + "){it.kind.name},14,accent,card)
            Switch(this).apply { text="Enabled"; isChecked=r.enabled; card.addView(this); setOnCheckedChangeListener { _,checked -> update(r.copy(enabled=checked)) } }
            button("Edit / duplicate / delete",card) { editor(r) }
        }
    }
    private fun editor(old: Rule?) {
        page(if(old==null) "New automation" else "Edit automation")
        val name=edit("Automation name",old?.name.orEmpty())
        val enabled=Switch(this).apply { text="Enabled"; isChecked=old?.enabled ?: false; root.addView(this) }
        label("Triggers · any selected",20,accent)
        label("Battery text = percentage; time = HH:mm; Wi-Fi = CONNECTED/DISCONNECTED; Bluetooth = CONNECTED/DISCONNECTED plus device name; app opened = package name. These need the background monitor.",13)
        val triggers=Trigger.entries.map { t -> CheckBox(this).apply { text=t.name; isChecked=t in (old?.triggers ?: listOf(Trigger.MANUAL)); root.addView(this) } }
        label("Location zone (only for LOCATION trigger). Text: ENTERED or EXITED. Start location monitor separately.",14)
        val latitude=edit("Latitude",old?.zone?.latitude?.toString().orEmpty())
        val longitude=edit("Longitude",old?.zone?.longitude?.toString().orEmpty())
        val radius=edit("Radius in metres (100–100000)",old?.zone?.radius?.toString() ?: "200")
        label("Trusted SMS numbers (required for SMS)")
        val trusted=edit("UK number or +44 number, one per line",old?.trusted?.joinToString("\n").orEmpty())
        label("Text conditions · all must match",20,accent)
        val conditionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val conditions=mutableListOf<Triple<LinearLayout,Spinner,EditText>>()
        fun condition(c: Condition) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; conditionBox.addView(this) }
            val item=Triple(row,pick(Match.entries,c.kind,row),edit("Text",c.value,row)); conditions.add(item)
            button("Remove condition",row) { conditions.remove(item); conditionBox.removeView(row) }
        }
        old?.conditions?.forEach(::condition)
        button("+ Condition") { condition(Condition(Match.EXACTLY,"")) }
        label("Actions · run in order",20,accent)
        val actionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val actions=mutableListOf<Triple<LinearLayout,Spinner,EditText>>()
        fun action(a: Step) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; actionBox.addView(this) }
            val item=Triple(row,pick(Action.entries,a.kind,row),edit("Notification text, 0–100 or app package name",a.value,row)); actions.add(item)
            button("Remove action",row) { actions.remove(item); actionBox.removeView(row) }
        }
        (old?.actions ?: listOf(Step(Action.NOTIFY,"Hello"))).forEach(::action)
        button("+ Action") { action(Step(Action.NOTIFY)) }
        fun read(): Rule? {
            val ts=Trigger.entries.filterIndexed { index,_ -> triggers[index].isChecked }
            val numbers=trusted.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            if(name.text.isBlank() || ts.isEmpty() || actions.isEmpty() || (Trigger.SMS in ts && (numbers.isEmpty() || numbers.any { android.telephony.PhoneNumberUtils.formatNumberToE164(it,"GB")==null }))) {
                Toast.makeText(this,"Enter a name, triggers, actions and valid trusted SMS numbers",Toast.LENGTH_LONG).show(); return null
            }
            val zone=if(Trigger.LOCATION in ts) runCatching { Zone(latitude.text.toString().toDouble(),longitude.text.toString().toDouble(),radius.text.toString().toFloat()) }.getOrNull() else null
            if(Trigger.LOCATION in ts && zone==null) { Toast.makeText(this,"Enter valid coordinates and a radius",Toast.LENGTH_LONG).show(); return null }
            return Rule(old?.id ?: UUID.randomUUID().toString(),name.text.toString(),enabled.isChecked,ts,numbers,conditions.map { Condition(Match.entries[it.second.selectedItemPosition],it.third.text.toString()) },actions.map { Step(Action.entries[it.second.selectedItemPosition],it.third.text.toString()) },zone)
        }
        button("Save automation") { read()?.let(::update) }
        if (old!=null && Store.rules(this).any { it.id==old.id }) {
            button("Run actions now (manual test)") { read()?.let { r -> AlertDialog.Builder(this).setMessage("Run these actions now?").setPositiveButton("Run") { _,_ -> Engine.execute(this,r); history() }.setNegativeButton("Cancel",null).show() } }
            button("Duplicate") { read()?.let { update(it.copy(id=UUID.randomUUID().toString(),name=it.name+" (copy)",enabled=false)) } }
            button("Delete") { AlertDialog.Builder(this).setMessage("Delete ${old.name}?").setPositiveButton("Delete") { _,_ -> Store.save(this,Store.rules(this).filterNot { it.id==old.id }); home() }.setNegativeButton("Cancel",null).show() }
        }
        button("Cancel") { home() }
    }
    private fun permissions() {
        page("Permissions")
        val admin=ComponentName(this,LockAdmin::class.java)
        label("SMS access: "+(checkSelfPermission(Manifest.permission.RECEIVE_SMS)==PackageManager.PERMISSION_GRANTED))
        button("Grant SMS permission") { requestPermissions(arrayOf(Manifest.permission.RECEIVE_SMS),1) }
        label("Device admin: "+getSystemService(DevicePolicyManager::class.java).isAdminActive(admin))
        button("Activate screen lock permission") { startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,admin).putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,"Allows Goose Automations to lock the screen when a rule matches.")) }
        button("Notification access") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        button("Allow notifications") { if(android.os.Build.VERSION.SDK_INT>=33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),2) }
        button("Allow Bluetooth events") { if(android.os.Build.VERSION.SDK_INT>=31) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),3) }
        button("Allow app-open events") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        button("Allow changing brightness") { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,android.net.Uri.parse("package:$packageName"))) }
        label("Optional navigation actions only: Home, Back and Recents. They never read screen content and cannot run from SMS or notification rules.",14)
        button("Allow navigation actions") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        label("Samsung: Settings → Apps → Goose Automations → Battery → Unrestricted. In Battery → Background usage limits, add this app to Never auto sleeping apps.")
        button("Open app settings") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) }
        button("Back") { home() }
    }
    private fun history() { page("Execution history"); Store.logs(this).ifEmpty { listOf("No actions yet") }.forEach { label(it,14) }; button("Back") { home() } }
    private fun transfer() {
        page("Import / export")
        label("Export includes trusted numbers. Keep it private. Imported rules start disabled.")
        val data=edit("Paste automation JSON",JSONArray(Store.rules(this).map { it.json() }).toString(2))
        button("Copy export") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Goose automations",data.text.toString())) }
        button("Import as disabled copies") { runCatching { JSONArray(data.text.toString()).objects().map { Rule.from(it).copy(id=UUID.randomUUID().toString(),enabled=false) } }.onSuccess { Store.save(this,Store.rules(this)+it); home() }.onFailure { Toast.makeText(this,"Invalid automation JSON",Toast.LENGTH_LONG).show() } }
        button("Back") { home() }
    }
}
