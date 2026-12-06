package com.abrothers.islamicprime
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
class MaintenanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try { Recovery.ensure(context);PrayerAlarms.refresh(context);if(PrayerData.city(context)!=null)Recovery.fetchSoon(context) }
        catch(e:Exception){Diagnostics.error(context,"Background restart",e)}
    }
}
