package com.abrothers.islamicprime

import android.app.*
import android.content.*

internal object ExactDelivery {
    fun arm(c:Context,a:AlarmManager,time:Long,operation:PendingIntent){
        val show=PendingIntent.getActivity(c,601,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        try { a.setAlarmClock(AlarmManager.AlarmClockInfo(time,show),operation) }
        catch(e:RuntimeException){Diagnostics.error(c,"Alarm clock mode failed, trying exact while idle",e);a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,operation)}
    }
}
internal object AzanChoices {
    const val Fajr="fajr_standard.mp3"
    const val Full="full_standard.mp3"
    fun default(i:Int)=if(i==0)Fajr else Full
    fun full(i:Int):List<Pair<String,String>> = if(i==0) listOf(Fajr to "Fajr Azan", "fajr_junaid.mp3" to "Fajr Junaid Jamshed") else listOf(Full to "${PrayerData.names[i]} Azan", "full_junaid.mp3" to "${PrayerData.names[i]} Junaid Jamshed", "full_asad.mp3" to "${PrayerData.names[i]} Qari Asad Raza Attari")
    val short=listOf("short_7.mp3" to "Allahu Akbar","short_salah.mp3" to "Hayya alas Salah Asad Attari","short_falah.mp3" to "Hayya alal Falah")
    val alerts=listOf("alert:beep" to "Beep","alert:tts" to "TTS","alert:both" to "Beep and TTS")
    fun read(c:Context,i:Int):String {
        val s=PrayerData.prefs(c).getString("sound$i",default(i))?:default(i)
        return when(s){"azan_normal.mp3"->default(i);"AZAN By Junaid Jamshed.mp3"->"full_junaid.mp3";"fajar AZAN By Junaid Jamshed.mp3"->"fajr_junaid.mp3";"azan_7.mp3"->"short_7.mp3";"short_azan.mp3"->"short_salah.mp3";else->s.takeIf{it.startsWith("alert:")||it.startsWith("custom:")||it in (full(0)+full(1)+short).map{p->p.first}}?:default(i)}
    }
}
