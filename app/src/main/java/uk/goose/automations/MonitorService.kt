package uk.goose.automations

import android.app.*
import android.bluetooth.BluetoothDevice
import android.content.*
import android.net.*
import android.os.*
import java.text.SimpleDateFormat
import java.util.*

/** Optional, visible monitor for events that need a live receiver. */
class MonitorService : Service() {
    companion object {
        @Volatile var running = false; private set
        @Volatile private var active: MonitorService? = null
        fun refreshPolling() { active?.let { service -> service.handler.post { service.updatePolling() } } }
    }
    private val handler = Handler(Looper.getMainLooper())
    private var lastBattery: Int? = null
    private var lastTime = ""
    private var lastAppScan = System.currentTimeMillis()
    private var lastApp = ""
    private var lastWifi: Boolean? = null
    private var lastNetwork: Boolean? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
                    val scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,100)
                    if (level>=0 && scale>0) {
                        val percent=level*100/scale
                        if (lastBattery!=null && lastBattery!=percent) Engine.dispatch(c,Event(Trigger.BATTERY,percent.toString()))
                        lastBattery=percent
                    }
                }
                Intent.ACTION_POWER_CONNECTED -> Engine.dispatch(c,Event(Trigger.CHARGING))
                Intent.ACTION_POWER_DISCONNECTED -> Engine.dispatch(c,Event(Trigger.UNPLUGGED))
                Intent.ACTION_BATTERY_LOW -> Engine.dispatch(c,Event(Trigger.BATTERY_LOW))
                Intent.ACTION_BATTERY_OKAY -> Engine.dispatch(c,Event(Trigger.BATTERY_OKAY))
                Intent.ACTION_SCREEN_ON -> Engine.dispatch(c,Event(Trigger.SCREEN_ON))
                Intent.ACTION_SCREEN_OFF -> Engine.dispatch(c,Event(Trigger.SCREEN_OFF))
                Intent.ACTION_USER_PRESENT -> Engine.dispatch(c,Event(Trigger.DEVICE_UNLOCKED))
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> Engine.dispatch(c,Event(Trigger.AIRPLANE_MODE,if(i.getBooleanExtra("state",false)) "ON" else "OFF"))
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> Engine.dispatch(c,Event(Trigger.POWER_SAVE,if(getSystemService(PowerManager::class.java).isPowerSaveMode) "ON" else "OFF"))
                Intent.ACTION_TIME_TICK -> {
                    if(Store.rules(c).any { it.enabled && Trigger.TIME in it.triggers }) {
                        val time=SimpleDateFormat("HH:mm",Locale.UK).format(Date())
                        if(lastTime!=time) { lastTime=time; Engine.dispatch(c,Event(Trigger.TIME,time)) }
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device = if (Build.VERSION.SDK_INT>=33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE,BluetoothDevice::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    val state=if(i.action==BluetoothDevice.ACTION_ACL_CONNECTED) "CONNECTED" else "DISCONNECTED"
                    val name = runCatching { device?.name.orEmpty() }.getOrDefault("")
                    Engine.dispatch(c,Event(Trigger.BLUETOOTH,"$state $name".trim(),name))
                }
            }
        }
    }
    private val appPoll = object : Runnable {
        override fun run() {
            if(!Store.rules(this@MonitorService).any { it.enabled && Trigger.APP_OPENED in it.triggers }) return
            val now=System.currentTimeMillis()
            if(now-lastAppScan>=0L) {
                    runCatching {
                        val usage=getSystemService(android.app.usage.UsageStatsManager::class.java)
                        val events=usage.queryEvents(lastAppScan,now)
                        val event=android.app.usage.UsageEvents.Event()
                        while(events!=null && events.hasNextEvent()) {
                            events.getNextEvent(event)
                            if(event.eventType==android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED && event.packageName!=lastApp) {
                                lastApp=event.packageName
                                Engine.dispatch(this@MonitorService,Event(Trigger.APP_OPENED,lastApp,lastApp))
                            }
                        }
                    }
                lastAppScan=now
            }
            handler.postDelayed(this,5000L)
        }
    }
    private fun updatePolling() {
        handler.removeCallbacks(appPoll)
        lastAppScan=System.currentTimeMillis()
        if(Store.rules(this).any { it.enabled && Trigger.APP_OPENED in it.triggers }) handler.postDelayed(appPoll,5000L)
    }
    private fun wifiCheck() {
        val manager=getSystemService(ConnectivityManager::class.java)
        val now=manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
        if(lastWifi!=null && lastWifi!=now) Engine.dispatch(this,Event(Trigger.WIFI,if(now) "CONNECTED" else "DISCONNECTED"))
        lastWifi=now
        val connected=manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)==true
        if(lastNetwork!=null && lastNetwork!=connected) Engine.dispatch(this,Event(Trigger.NETWORK,if(connected) "CONNECTED" else "DISCONNECTED"))
        lastNetwork=connected
    }
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("monitor","Automation monitor",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        startForeground(100,Notification.Builder(this,"monitor").setSmallIcon(android.R.drawable.ic_menu_manage).setContentTitle("Goose Automations is monitoring events").setContentText("Tap to manage or stop monitoring").setContentIntent(open).setOngoing(true).build())
        running=true
        active=this
        val filter=IntentFilter().apply {
            listOf(Intent.ACTION_BATTERY_CHANGED,Intent.ACTION_POWER_CONNECTED,Intent.ACTION_POWER_DISCONNECTED,Intent.ACTION_TIME_TICK,
                Intent.ACTION_BATTERY_LOW,Intent.ACTION_BATTERY_OKAY,Intent.ACTION_SCREEN_ON,Intent.ACTION_SCREEN_OFF,Intent.ACTION_USER_PRESENT,
                Intent.ACTION_AIRPLANE_MODE_CHANGED,PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,BluetoothDevice.ACTION_ACL_CONNECTED,BluetoothDevice.ACTION_ACL_DISCONNECTED).forEach { addAction(it) }
        }
        if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,Context.RECEIVER_EXPORTED) else @Suppress("DEPRECATION") registerReceiver(receiver,filter)
        wifiCheck()
        callback=object: ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { handler.post { wifiCheck() } }
            override fun onLost(network: Network) { handler.post { wifiCheck() } }
            override fun onCapabilitiesChanged(network: Network,capabilities: NetworkCapabilities) { handler.post { wifiCheck() } }
        }
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback!!)
        updatePolling()
    }
    override fun onStartCommand(i: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onDestroy() {
        running=false
        active=null
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(receiver) }
        callback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        super.onDestroy()
    }
}
