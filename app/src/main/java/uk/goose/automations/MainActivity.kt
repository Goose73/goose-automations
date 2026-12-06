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
    private var appendContact=false
    private data class ConditionRow(val row: LinearLayout,val subject: Spinner,val match: Spinner,val value: EditText)
    private data class ActionRow(val row: LinearLayout,val action: Spinner,val value: EditText,val recipient: EditText)
    private val accent = Color.rgb(119,231,187)
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    override fun onCreate(state: Bundle?) { super.onCreate(state); home(); if(state==null) shortcutPrompt(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); home(); shortcutPrompt(intent) }
    private fun shortcutPrompt(intent: Intent) {
        val id=intent.getStringExtra("goose_manual_rule") ?: return
        val r=Store.rules(this).firstOrNull { it.id==id && it.enabled && Trigger.MANUAL in it.triggers } ?: return
        AlertDialog.Builder(this).setTitle(r.name).setMessage("Run this automation now?").setPositiveButton("Run") { _,_ -> if(r.matches(Event(Trigger.MANUAL),DeviceState(this)::get)) Engine.execute(this,r) else Toast.makeText(this,"Conditions not met",Toast.LENGTH_SHORT).show() }.setNegativeButton("Cancel",null).show()
    }
    private fun pinRule(r: Rule) {
        val manager=getSystemService(android.content.pm.ShortcutManager::class.java)
        if(!manager.isRequestPinShortcutSupported) { Toast.makeText(this,"Launcher does not support pinned shortcuts",Toast.LENGTH_SHORT).show(); return }
        val info=android.content.pm.ShortcutInfo.Builder(this,r.id).setShortLabel(r.name.take(30)).setIcon(android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_menu_manage)).setIntent(Intent(this,MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("goose_manual_rule",r.id)).build()
        manager.requestPinShortcut(info,null)
    }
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
        adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,values.map { value -> when(value) { is Trigger -> "${value.category} · ${value.name.replace('_',' ')}"; is Action -> "${value.category} · ${value.name.replace('_',' ')}"; is Subject -> "${value.category} · ${value.name.replace('_',' ')}"; else -> value.toString().replace('_',' ') } }); setSelection(values.indexOf(current).coerceAtLeast(0)); parent.addView(this)
    }
    private fun chooseApp(onChosen: (String)->Unit) {
        val apps=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0).distinctBy { it.activityInfo.packageName }.sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        AlertDialog.Builder(this).setTitle("Choose an app").setItems(apps.map { "${it.loadLabel(packageManager)}\n${it.activityInfo.packageName}" }.toTypedArray()) { _,i -> onChosen(apps[i].activityInfo.packageName) }.setNegativeButton("Cancel",null).show()
    }
    private fun chooseContact(field: EditText,append: Boolean) {
        senderField=field; appendContact=append
        runCatching { startActivityForResult(Intent(Intent.ACTION_PICK,android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),42) }.onFailure { Toast.makeText(this,"No contacts picker available",Toast.LENGTH_SHORT).show() }
    }
    private fun update(rule: Rule) {
        if(rule.enabled) {
            val error=rule.validationError()
            if(error!=null) { Toast.makeText(this,error,Toast.LENGTH_LONG).show(); editor(rule.copy(enabled=false)); return }
        }
        Store.save(this,Store.rules(this).filterNot { it.id==rule.id }+rule); home()
    }
    private fun home() {
        page("Goose Automations")
        label("Your phone. Your rules. Offline by default.",16)
        button("Check for updates") {
            val version=packageManager.getPackageInfo(packageName,0).versionName ?: "Unknown"
            AlertDialog.Builder(this).setTitle("Goose Automations $version").setMessage("Open the official release page to download a newer APK. Android will keep your automations when the signing key matches. Install updates only from this repository.").setPositiveButton("Open releases") { _,_ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/Goose73/goose-automations/releases/latest"))) }.onFailure { Toast.makeText(this,"No browser available",Toast.LENGTH_SHORT).show() }
            }.setNegativeButton("Cancel",null).show()
        }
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
            if(Trigger.MANUAL in r.triggers) button("Run automation",card) {
                if(r.matches(Event(Trigger.MANUAL),DeviceState(this)::get)) { Engine.execute(this,r); history() }
                else Toast.makeText(this,"Automation disabled or conditions not met",Toast.LENGTH_SHORT).show()
            }
            if(Trigger.MANUAL in r.triggers) button("Add home-screen shortcut",card) { pinRule(r) }
            button("Edit / duplicate / delete",card) { editor(r) }
        }
    }
    private fun editor(old: Rule?) {
        page(if(old==null) "New automation" else "Edit automation")
        val name=edit("Automation name",old?.name.orEmpty())
        val enabled=Switch(this).apply { text="Enabled"; isChecked=old?.enabled ?: false; root.addView(this) }
        label("WHEN · trigger blocks (any)",20,accent)
        label("Choose one or more events. Many device events need the background monitor.",13)
        val selected=(old?.triggers ?: listOf(Trigger.MANUAL)).toMutableSet()
        val triggerRows=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        var updateVisibility: ()->Unit = {}
        fun showTriggers() { triggerRows.removeAllViews(); selected.forEach { t -> button("${t.category} · ${t.name.replace('_',' ')}  ×",triggerRows) { selected.remove(t); showTriggers() } }; updateVisibility() }
        showTriggers()
        button("+ Trigger block") {
            val categories=Trigger.entries.map { it.category }.distinct()
            AlertDialog.Builder(this).setTitle("Trigger category").setItems(categories.toTypedArray()) { _,i ->
                val choices=Trigger.entries.filter { it.category==categories[i] }
                AlertDialog.Builder(this).setTitle(categories[i]).setItems(choices.map { it.name.replace('_',' ') }.toTypedArray()) { _,j -> selected.add(choices[j]); showTriggers() }.show()
            }.show()
        }
        val locationBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        label("Location zone · ENTERED or EXITED. Start location monitor separately.",14,parent=locationBox)
        val latitude=edit("Latitude",old?.zone?.latitude?.toString().orEmpty(),locationBox)
        val longitude=edit("Longitude",old?.zone?.longitude?.toString().orEmpty(),locationBox)
        val radius=edit("Radius in metres (100–100000)",old?.zone?.radius?.toString() ?: "200",locationBox)
        val smsBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        label("Trusted SMS senders",20,accent,smsBox)
        val trusted=edit("UK number or +44 number, one per line",old?.trusted?.joinToString("\n").orEmpty(),smsBox)
        button("Choose trusted sender from contacts",smsBox) { chooseContact(trusted,true) }
        val notificationBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        label("Trusted notification apps",20,accent,notificationBox)
        val trustedApps=edit("Package names, one per line",old?.trustedApps?.joinToString("\n").orEmpty(),notificationBox)
        button("Choose trusted notification app",notificationBox) { chooseApp { pkg -> trustedApps.append(if(trustedApps.text.isNotBlank()) "\n$pkg" else pkg) } }
        updateVisibility={ locationBox.visibility=if(Trigger.LOCATION in selected) android.view.View.VISIBLE else android.view.View.GONE; smsBox.visibility=if(Trigger.SMS in selected) android.view.View.VISIBLE else android.view.View.GONE; notificationBox.visibility=if(selected.any { it==Trigger.NOTIFICATION || it==Trigger.WHATSAPP_NOTIFICATION }) android.view.View.VISIBLE else android.view.View.GONE }
        updateVisibility()
        label("IF · condition blocks (all)",20,accent)
        val conditionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val conditions=mutableListOf<ConditionRow>()
        fun condition(c: Condition) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.rgb(40,54,73)); conditionBox.addView(this,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) }) }
            val item=ConditionRow(row,pick(Subject.entries,c.subject,row),pick(Match.entries,c.kind,row),edit("Compare with (text, number, true/false)",c.value,row)); conditions.add(item)
            button("Remove condition",row) { conditions.remove(item); conditionBox.removeView(row) }
        }
        old?.conditions?.forEach(::condition)
        button("+ Condition block") {
            val categories=Subject.entries.map { it.category }.distinct()
            AlertDialog.Builder(this).setTitle("Condition category").setItems(categories.toTypedArray()) { _,i ->
                val options=Subject.entries.filter { it.category==categories[i] }
                AlertDialog.Builder(this).setTitle(categories[i]).setItems(options.map { it.name.replace('_',' ') }.toTypedArray()) { _,j ->
                    condition(Condition(Match.EXACTLY,"",options[j]))
                }.show()
            }.show()
        }
        label("THEN · action blocks (in order)",20,accent)
        val actionBox=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; root.addView(this) }
        val actions=mutableListOf<ActionRow>()
        fun action(a: Step) {
            val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(Color.rgb(35,68,54)); actionBox.addView(this,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) }) }
            val item=ActionRow(row,pick(Action.entries,a.kind,row),edit("Block value",a.value,row),edit("Recipient (set locally)",a.recipient,row)); actions.add(item)
            val appButton=button("Choose app",row) { chooseApp { item.value.setText(it) } }
            val contactButton=button("Choose recipient",row) { chooseContact(item.recipient,false) }
            val valueButton=button("Choose value",row) {
                val kind=Action.entries[item.action.selectedItemPosition.coerceAtLeast(0)]
                val options=when(kind) {
                    Action.OPEN_SETTINGS -> listOf("WIFI","BLUETOOTH","SOUND","DISPLAY","BATTERY","SECURITY","ACCESSIBILITY","LOCATION","AIRPLANE","APPS","NETWORK","DND","NOTIFICATIONS")
                    Action.SET_RINGER_MODE -> listOf("NORMAL","VIBRATE","SILENT")
                    else -> listOf("ON","OFF")
                }
                AlertDialog.Builder(this).setTitle("Choose value").setItems(options.toTypedArray()) { _,i -> item.value.setText(options[i]) }.show()
            }
            fun showFields() {
                val kind=Action.entries[item.action.selectedItemPosition.coerceAtLeast(0)]
                val hasRecipient=kind in setOf(Action.DRAFT_SMS,Action.DRAFT_EMAIL,Action.DIAL_NUMBER,Action.DRAFT_WHATSAPP)
                item.recipient.visibility=if(hasRecipient) android.view.View.VISIBLE else android.view.View.GONE
                item.recipient.hint=if(kind==Action.DRAFT_WHATSAPP) "Optional: BUSINESS; otherwise choose inside WhatsApp" else "Recipient (set locally)"
                appButton.visibility=if(kind in setOf(Action.LAUNCH_APP,Action.APP_INFO)) android.view.View.VISIBLE else android.view.View.GONE
                contactButton.visibility=if(kind in setOf(Action.DRAFT_SMS,Action.DIAL_NUMBER)) android.view.View.VISIBLE else android.view.View.GONE
                valueButton.visibility=if(kind in setOf(Action.OPEN_SETTINGS,Action.SET_RINGER_MODE,Action.AUTO_BRIGHTNESS,Action.AUTO_ROTATE,Action.FLASHLIGHT)) android.view.View.VISIBLE else android.view.View.GONE
                item.value.visibility=if(kind in setOf(Action.LOCK,Action.PLAY_PAUSE,Action.PLAY,Action.PAUSE,Action.NEXT_TRACK,Action.PREVIOUS_TRACK,Action.STOP_MEDIA,Action.HOME,Action.BACK,Action.RECENTS,Action.OPEN_CAMERA,Action.DIAL_NUMBER,Action.ELSE,Action.END_IF)) android.view.View.GONE else android.view.View.VISIBLE
                item.value.hint=when(kind) { Action.VOLUME,Action.RING_VOLUME,Action.NOTIFICATION_VOLUME,Action.BRIGHTNESS -> "0–100"; Action.SCREEN_TIMEOUT -> "Seconds (5–120)"; Action.VIBRATE -> "Milliseconds (1–5000)"; Action.AUTO_BRIGHTNESS,Action.AUTO_ROTATE,Action.FLASHLIGHT -> "ON or OFF"; Action.SET_RINGER_MODE -> "NORMAL, VIBRATE or SILENT"; Action.OPEN_SETTINGS -> "WIFI, BLUETOOTH, SOUND, SECURITY…"; Action.OPEN_URL -> "HTTPS URL"; Action.OPEN_MAP -> "Place or address"; Action.LAUNCH_APP,Action.APP_INFO -> "App package name"; else -> "Message text or blank for parameterless blocks" }
            }
            item.action.onItemSelectedListener=object: AdapterView.OnItemSelectedListener { override fun onItemSelected(p: AdapterView<*>?,v: android.view.View?,position: Int,id: Long) { showFields() }; override fun onNothingSelected(p: AdapterView<*>?) {} }
            showFields()
            if(a.kind in Logic.kinds) label(when(a.kind) { Action.IF -> "Subject|comparison|value, e.g. BATTERY_PERCENT|AT_MOST|20 or VAR:count|AT_LEAST|3"; Action.WAIT -> "Seconds, 0–30"; Action.SET_VARIABLE -> "name=value"; Action.ADD_NUMBER -> "name=number"; else -> "Branch marker" },13,parent=row)
            button("Remove action",row) { actions.remove(item); actionBox.removeView(row) }
            button("Move up",row) { val index=actions.indexOf(item); if(index>0) { actions.removeAt(index); actions.add(index-1,item); actionBox.removeView(row); actionBox.addView(row,index-1) } }
        }
        (old?.actions ?: listOf(Step(Action.NOTIFY,"Hello"))).forEach(::action)
        button("+ Action block") {
            val categories=Action.entries.map { it.category }.distinct()
            AlertDialog.Builder(this).setTitle("Action category").setItems(categories.toTypedArray()) { _,i ->
                val options=Action.entries.filter { it.category==categories[i] }
                AlertDialog.Builder(this).setTitle(categories[i]).setItems(options.map { it.name.replace('_',' ') }.toTypedArray()) { _,j -> action(Step(options[j])) }.show()
            }.show()
        }
        button("+ IF / ELSE group") { action(Step(Action.IF,"BATTERY_PERCENT|AT_MOST|20")); action(Step(Action.ELSE)); action(Step(Action.END_IF)) }
        button("Insert reusable action group") {
            val groups=Store.rules(this).filter { it.id!=old?.id }
            if(groups.isEmpty()) Toast.makeText(this,"Create another automation first",Toast.LENGTH_SHORT).show()
            else AlertDialog.Builder(this).setTitle("Copy blocks from automation").setItems(groups.map { it.name }.toTypedArray()) { _,i -> groups[i].actions.forEach { action(it.copy(recipient="")) } }.show()
        }
        fun read(): Rule? {
            val ts=selected.toList()
            val numbers=trusted.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            val packages=trustedApps.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            if(ts.any { it==Trigger.NOTIFICATION || it==Trigger.WHATSAPP_NOTIFICATION } && packages.isEmpty()) { Toast.makeText(this,"Choose trusted notification app packages",Toast.LENGTH_LONG).show(); return null }
            if(name.text.isBlank() || ts.isEmpty() || actions.isEmpty() || (Trigger.SMS in ts && (numbers.isEmpty() || numbers.any { android.telephony.PhoneNumberUtils.formatNumberToE164(it,"GB")==null }))) {
                Toast.makeText(this,"Enter a name, triggers, actions and valid trusted SMS numbers",Toast.LENGTH_LONG).show(); return null
            }
            val zone=if(Trigger.LOCATION in ts) runCatching { Zone(latitude.text.toString().toDouble(),longitude.text.toString().toDouble(),radius.text.toString().toFloat()) }.getOrNull() else null
            if(Trigger.LOCATION in ts && zone==null) { Toast.makeText(this,"Enter valid coordinates and a radius",Toast.LENGTH_LONG).show(); return null }
            return Rule(old?.id ?: UUID.randomUUID().toString(),name.text.toString(),enabled.isChecked,ts,numbers,conditions.map { Condition(Match.entries[it.match.selectedItemPosition],it.value.text.toString(),Subject.entries[it.subject.selectedItemPosition]) },actions.map { Step(Action.entries[it.action.selectedItemPosition],it.value.text.toString(),it.recipient.text.toString()) },zone,packages)
        }
        button("Save automation") { read()?.let(::update) }
        button("Simulate (no actions performed)") { read()?.let { r ->
            val fields=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),0,dp(16),0) }
            val trigger=pick(r.triggers,r.triggers.first(),fields)
            val input=edit("Sample event text","",fields)
            val source=edit("Sample sender or app package","",fields)
            AlertDialog.Builder(this).setTitle("Simulation").setView(fields).setPositiveButton("Preview") { _,_ ->
                val event=Event(r.triggers[trigger.selectedItemPosition],input.text.toString(),source.text.toString())
                val state=DeviceState(this)
                val result=runCatching {
                    val matches=r.copy(enabled=true).matches(event,state::get)
                    val path=if(matches) Logic(r.actions,event,state::get).preview().joinToString("\n") else "No actions would run."
                    "Trigger, trust and conditions: ${if(matches) "PASS" else "BLOCKED"}\n\n$path"
                }.getOrElse { it.message ?: "Invalid logic" }
                AlertDialog.Builder(this).setTitle("Dry run · no device actions").setMessage(result).setPositiveButton("OK",null).show()
            }.setNegativeButton("Cancel",null).show()
        } }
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
        button("Allow flashlight control") { requestPermissions(arrayOf(Manifest.permission.CAMERA),5) }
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
            42 -> runCatching { contentResolver.query(uri,arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use { cursor -> if(cursor.moveToFirst()) cursor.getString(0) else null } }.onSuccess { number -> if(!number.isNullOrBlank()) senderField?.let { if(appendContact) it.append(if(it.text.isNotBlank()) "\n$number" else number) else it.setText(number) } }.onFailure { Toast.makeText(this,"Could not read selected contact",Toast.LENGTH_SHORT).show() }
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
