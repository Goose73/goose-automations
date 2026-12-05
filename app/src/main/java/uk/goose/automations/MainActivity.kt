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
    private var senderField: EditText? = null
    private val accent = Color.rgb(119,231,187)
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    override fun onCreate(state: Bundle?) { super.onCreate(state); home() }
    override fun onResume() { super.onResume() }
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
        button("Generate blocks with AI") { aiGuide() }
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
        label("WHEN · trigger blocks (any)",20,accent)
        label("Battery text = percentage; time = HH:mm; Wi-Fi = CONNECTED/DISCONNECTED; Bluetooth = CONNECTED/DISCONNECTED plus device name; app opened = package name. These need the background monitor.",13)
        val triggers=Trigger.entries.map { t -> CheckBox(this).apply { text=t.name; isChecked=t in (old?.triggers ?: listOf(Trigger.MANUAL)); root.addView(this) } }
        label("Location zone (only for LOCATION trigger). Text: ENTERED or EXITED. Start location monitor separately.",14)
        val latitude=edit("Latitude",old?.zone?.latitude?.toString().orEmpty())
        val longitude=edit("Longitude",old?.zone?.longitude?.toString().orEmpty())
        val radius=edit("Radius in metres (100–100000)",old?.zone?.radius?.toString() ?: "200")
        label("Trusted signals · approved sources",20,accent)
        label("Trusted SMS numbers (required for SMS)")
        val trusted=edit("UK number or +44 number, one per line",old?.trusted?.joinToString("\n").orEmpty())
        senderField=trusted
        button("Choose trusted sender from contacts") { runCatching { startActivityForResult(Intent(Intent.ACTION_PICK,android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),42) }.onFailure { Toast.makeText(this,"No contacts picker available",Toast.LENGTH_SHORT).show() } }
        label("Trusted notification apps (required for notification rules)")
        val trustedApps=edit("Package names, one per line",old?.trustedApps?.joinToString("\n").orEmpty())
        label("IF · condition blocks (all)",20,accent)
        val conditionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val conditions=mutableListOf<Triple<LinearLayout,Spinner,EditText>>()
        fun condition(c: Condition) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.rgb(40,54,73)); conditionBox.addView(this,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) }) }
            val item=Triple(row,pick(Match.entries,c.kind,row),edit("Text",c.value,row)); conditions.add(item)
            button("Remove condition",row) { conditions.remove(item); conditionBox.removeView(row) }
        }
        old?.conditions?.forEach(::condition)
        button("+ Condition") { condition(Condition(Match.EXACTLY,"")) }
        label("THEN · action blocks (in order)",20,accent)
        val actionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val actions=mutableListOf<Triple<LinearLayout,Spinner,EditText>>()
        fun action(a: Step) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.rgb(35,68,54)); actionBox.addView(this,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) }) }
            val item=Triple(row,pick(Action.entries,a.kind,row),edit("Notification text, 0–100 or app package name",a.value,row)); actions.add(item)
            button("Remove action",row) { actions.remove(item); actionBox.removeView(row) }
            button("Move up",row) { val index=actions.indexOf(item); if(index>0) { actions.removeAt(index); actions.add(index-1,item); actionBox.removeView(row); actionBox.addView(row,index-1) } }
        }
        (old?.actions ?: listOf(Step(Action.NOTIFY,"Hello"))).forEach(::action)
        button("+ Action") { action(Step(Action.NOTIFY)) }
        fun read(): Rule? {
            val ts=Trigger.entries.filterIndexed { index,_ -> triggers[index].isChecked }
            val numbers=trusted.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            val packages=trustedApps.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            if(Trigger.NOTIFICATION in ts && packages.isEmpty()) { Toast.makeText(this,"Choose trusted notification app packages",Toast.LENGTH_LONG).show(); return null }
            if(name.text.isBlank() || ts.isEmpty() || actions.isEmpty() || (Trigger.SMS in ts && (numbers.isEmpty() || numbers.any { android.telephony.PhoneNumberUtils.formatNumberToE164(it,"GB")==null }))) {
                Toast.makeText(this,"Enter a name, triggers, actions and valid trusted SMS numbers",Toast.LENGTH_LONG).show(); return null
            }
            val zone=if(Trigger.LOCATION in ts) runCatching { Zone(latitude.text.toString().toDouble(),longitude.text.toString().toDouble(),radius.text.toString().toFloat()) }.getOrNull() else null
            if(Trigger.LOCATION in ts && zone==null) { Toast.makeText(this,"Enter valid coordinates and a radius",Toast.LENGTH_LONG).show(); return null }
            return Rule(old?.id ?: UUID.randomUUID().toString(),name.text.toString(),enabled.isChecked,ts,numbers,conditions.map { Condition(Match.entries[it.second.selectedItemPosition],it.third.text.toString()) },actions.map { Step(Action.entries[it.second.selectedItemPosition],it.third.text.toString()) },zone,packages)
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
        label("Import a .goose.json block file or paste its contents. All imports start disabled; trusted sources must be set on this phone.")
        val data=edit("Paste automation JSON",BlockFile.export(Store.rules(this)))
        button("Copy export") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Goose automations",data.text.toString())) }
        button("Import pasted blocks") { importBlocks(data.text.toString()) }
        button("Choose block file") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),40) }
        button("Save block file") { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"automations.goose.json"),41) }
        button("Back") { home() }
    }
    private fun importBlocks(data: String) {
        runCatching { BlockFile.parse(data) }.onSuccess { rules ->
            Store.save(this,Store.rules(this)+rules)
            if(rules.size==1) editor(rules.first()) else home()
        }.onFailure { Toast.makeText(this,"Invalid block file: ${it.message}",Toast.LENGTH_LONG).show() }
    }
    override fun onActivityResult(requestCode: Int,resultCode: Int,data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        when(requestCode) {
            40 -> runCatching { contentResolver.openInputStream(uri)!!.bufferedReader().use { reader -> val buf=CharArray(8192); val out=StringBuilder(); while(out.length<=2_000_000) { val n=reader.read(buf); if(n<0) break; out.append(buf,0,n) }; out.toString() } }.onSuccess(::importBlocks).onFailure { Toast.makeText(this,"Could not read file",Toast.LENGTH_LONG).show() }
            41 -> runCatching { contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(BlockFile.export(Store.rules(this))) } }.onSuccess { Toast.makeText(this,"Block file saved",Toast.LENGTH_SHORT).show() }.onFailure { Toast.makeText(this,"Could not save file",Toast.LENGTH_LONG).show() }
            42 -> runCatching { contentResolver.query(uri,arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use { cursor -> if(cursor.moveToFirst()) cursor.getString(0) else null } }.onSuccess { number -> if(!number.isNullOrBlank()) senderField?.let { it.append(if(it.text.isNotBlank()) "\n$number" else number) } }.onFailure { Toast.makeText(this,"Could not read selected contact",Toast.LENGTH_SHORT).show() }
        }
    }
    private fun aiGuide() {
        page("Generate blocks with AI")
        label("Copy the library link to ChatGPT or another AI and describe your automation. Ask for a .goose.json file. Import the file to edit the blocks visually; no script is executed.")
        label(BlockFile.LIBRARY_URL,14,accent)
        val prompt="Read ${BlockFile.LIBRARY_URL} and generate one compatible .goose.json file using the documented block IDs. Leave trusted sources empty and enabled false. My automation: "
        button("Copy library link") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Block library",BlockFile.LIBRARY_URL)) }
        button("Copy AI prompt") { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Block prompt",prompt)) }
        button("Import generated file") { transfer() }
        button("Back") { home() }
    }
}
