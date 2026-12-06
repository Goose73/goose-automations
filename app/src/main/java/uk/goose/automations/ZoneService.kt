package uk.goose.automations

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.os.Bundle
import android.os.Looper

/** User-started, on-device geofence monitor. Does not retain location readings. */
class ZoneService : Service(), LocationListener {
    companion object { @Volatile var running=false; private set }
    private val states=mutableMapOf<String,Pair<Zone,Boolean>>()
    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) { stopSelf(); return }
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("zones","Location monitor",NotificationManager.IMPORTANCE_LOW))
        val open=PendingIntent.getActivity(this,2,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        startForeground(101,Notification.Builder(this,"zones").setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("Goose Automations location monitor").setContentText("Location is checked locally; tap to manage").setContentIntent(open).setOngoing(true).build())
        running=true
        val provider=getSystemService(LocationManager::class.java)
        var registered=false
        for(p in listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)) {
            if(provider.isProviderEnabled(p)) runCatching { provider.requestLocationUpdates(p,15000L,50f,this,Looper.getMainLooper()); registered=true }
        }
        if(!registered) { Store.log(this,"Location monitor: enable Android location services"); stopSelf() }
    }
    override fun onStartCommand(i: Intent?,flags: Int,startId: Int)=START_NOT_STICKY
    override fun onLocationChanged(location: Location) {
        for(rule in Store.rules(this).filter { it.enabled && Trigger.LOCATION in it.triggers && it.zone!=null }) {
            val zone=rule.zone ?: continue
            val distance=FloatArray(1)
            Location.distanceBetween(location.latitude,location.longitude,zone.latitude,zone.longitude,distance)
            // Ignore uncertain fixes near the boundary instead of oscillating between states.
            val margin=location.accuracy.coerceAtLeast(10f)
            val inside=when { distance[0]+margin<zone.radius -> true; distance[0]-margin>zone.radius -> false; else -> continue }
            val previous=states.put(rule.id,Pair(zone,inside))
            if(previous!=null && previous.first==zone && previous.second!=inside) {
                val event=Event(Trigger.LOCATION,if(inside) "ENTERED" else "EXITED")
                if(rule.matches(event,DeviceState(this)::get)) Engine.execute(this,rule,event)
            }
        }
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("legacy Android callback") override fun onStatusChanged(provider: String?,status: Int,extras: Bundle?) {}
    override fun onDestroy() {
        running=false
        getSystemService(LocationManager::class.java).removeUpdates(this)
        super.onDestroy()
    }
}
