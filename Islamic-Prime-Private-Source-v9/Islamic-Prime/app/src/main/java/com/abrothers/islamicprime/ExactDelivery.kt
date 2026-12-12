package com.abrothers.islamicprime
import android.app.*
import android.content.*
import android.os.Build
internal object ExactDelivery {
    fun canExact(c:Context):Boolean{if(Build.VERSION.SDK_INT<31)return true;return try{c.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms()==true}catch(e:RuntimeException){Diagnostics.error(c,"Exact alarm access check failed",e);false}}
    fun arm(c:Context,a:AlarmManager,time:Long,operation:PendingIntent){
        val show=PendingIntent.getActivity(c,601,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        try { a.setAlarmClock(AlarmManager.AlarmClockInfo(time,show),operation) }
        catch(e:RuntimeException){Diagnostics.error(c,"Alarm clock mode failed, trying exact while idle",e);a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,operation)}
    }
}
internal object AzanChoices {
    const val Fajr="fajr_standard.ogg"
    const val Full="full_standard.ogg"
    fun default(i:Int)=if(i==0)Fajr else Full
    fun full(i:Int):List<Pair<String,String>> = if(i==0) listOf(Fajr to "Fajr Azan", "fajr_junaid.ogg" to "Fajr Junaid Jamshed") else listOf(Full to "${PrayerData.names[i]} Azan", "full_junaid.ogg" to "${PrayerData.names[i]} Junaid Jamshed", "full_asad.ogg" to "${PrayerData.names[i]} Qari Asad Raza Attari")
    val short=listOf("short_7.ogg" to "Allahu Akbar","short_salah.ogg" to "Hayya alas Salah Asad Attari","short_falah.ogg" to "Hayya alal Falah")
    val alerts=listOf("alert:beep" to "Beep","alert:tts" to "TTS","alert:both" to "Beep and TTS")
    fun read(c:Context,i:Int):String {
        val raw=PrayerData.prefs(c).getString("sound$i",default(i))?:default(i);val s=if(raw.endsWith(".mp3"))raw.removeSuffix(".mp3")+".ogg" else raw
        return when(s){"azan_normal.ogg"->default(i);"AZAN By Junaid Jamshed.ogg"->"full_junaid.ogg";"fajar AZAN By Junaid Jamshed.ogg"->"fajr_junaid.ogg";"azan_7.ogg"->"short_7.ogg";"short_azan.ogg"->"short_salah.ogg";else->s.takeIf{it.startsWith("alert:")||it.startsWith("custom:")||it in (full(0)+full(1)+short).map{p->p.first}}?:default(i)}
    }
}
