package com.abrothers.islamicprime
import java.io.File
import java.time.*
import org.json.JSONObject
fun main(args:Array<String>){
 val base=File(args[0]);for(h in 0..23){val paths=ClockCore.clips(h,0,false,"ayesha");check(paths==listOf("ayesha/$h.ogg"));check(File(base,paths.single()).length()>0)}
 for(i in 1..40)check(File(base,"zikr/azkar$i.ogg").length()>0)
 for(i in 0..4)for((f,_) in AzanChoices.full(i)+AzanChoices.short)check(File(base,"azan/$f").length()>0)
 check(File(base,"startup.ogg").length()>0)
 check(kotlin.math.abs(CompassMath.bearing(31.418,73.079)-260)<10)
 check(CompassMath.cardinal(359.0)=="North");check(CompassMath.delta(358.0,2.0)==4.0)
 check(CompassMath.cardinal(225.0)=="South West")
 val data=JSONObject(File(args[1]).readText()).getJSONArray("data");val cities=(0 until data.length()).map{data.getJSONObject(it)}
 check(PrayerData.matchArea(cities,listOf("3 Lahore - Sheikhupura - Faisalabad Rd, Mughal Pura Ahmedabad, Faisalabad, Punjab 38000, Pakistan"))==null)
 check(PrayerData.matchArea(cities,listOf("Mailsi"))?.getString("city_roman_url")=="mailsi")
 check(PrayerData.nearestFrom(cities,29.80167,72.18806)?.getString("city_roman_url")=="mailsi")
 println("PASS Islamic Prime Created by A Brothers assets, GPS catalog exact and nearest matching, and Qibla bearing")
}
