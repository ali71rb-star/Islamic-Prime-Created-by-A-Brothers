package com.abrothers.islamicprime

import java.io.File
import java.time.*
import org.json.JSONObject

fun main(args:Array<String>){
    val nov=PrayerData.parse(File(args[0]).readText(),YearMonth.of(2026,11)); check(nov.length()==30)
    val novShare=PrayerData.parse(File(args[1]).readText(),YearMonth.of(2026,11));check(novShare.length()==30)
    val dec=PrayerData.parse(File(args[2]).readText(),YearMonth.of(2026,12));check(dec.length()==31)
    val row=nov.getJSONArray("2026-11-22");check(row.toString()==novShare.getJSONArray("2026-11-22").toString())
    fun sec(s:String)=LocalTime.parse(s,PrayerData.fmt).toSecondOfDay()
    check(PrayerData.second(row,0,false)==sec("05:17:39 AM"))
    check(PrayerData.second(row,1,false)==sec("11:57:27 AM"))
    check(PrayerData.second(row,2,false)==sec("03:37:49 PM"))
    check(PrayerData.second(row,2,true)==sec("02:54:22 PM"))
    check(PrayerData.second(row,3,false)==sec("05:13:48 PM"))
    check(PrayerData.second(row,4,false)==sec("06:36:22 PM"))
    check(PrayerData.second(row,4,true)==sec("06:07:44 PM"))
    check(runCatching { PrayerData.parse(File(args[0]).readText(),YearMonth.of(2026,12)) }.isFailure)
    val us=JSONObject(File(args[3]).readText()).getJSONArray("data");val ny=(0 until us.length()).map { us.getJSONObject(it) }.first { it.getString("city_roman_url")=="new-york" }
    check(PrayerData.zone(ny,LocalDate.parse("2026-07-15"))==ZoneOffset.ofHours(-4))
    check(PrayerData.zone(ny,LocalDate.parse("2026-11-22"))==ZoneOffset.ofHours(-5))
    val now=Instant.parse("2026-11-21T23:59:59Z")
    check(ClockCore.nextUnmuted(now,ZoneOffset.UTC,10,1)?.toInstant()==Instant.parse("2026-11-22T01:00:00Z"))
    check(ClockCore.nextUnmuted(now,ZoneOffset.UTC,10,0xffffff)==null)
    println("PASS: 61 verified source dates, seven exact published times, Fiqh selection, timezone offsets, and daily mute boundaries")
}
