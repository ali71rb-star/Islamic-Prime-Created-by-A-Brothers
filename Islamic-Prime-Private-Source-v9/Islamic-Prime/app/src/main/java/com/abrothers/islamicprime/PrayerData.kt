package com.abrothers.islamicprime
import android.content.Context
import org.json.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.*
internal object PrayerData {
    const val site="https://www.dawateislami.net/prayer-times"
    private const val api="https://ptadmin-new.dibaadm.com/api"
    val names=listOf("Fajr","Zuhr","Asr","Maghrib","Isha")
    val pool=Executors.newSingleThreadExecutor()
    val fmt=DateTimeFormatter.ofPattern("hh:mm:ss a",Locale.US)
    private val monthFmt=DateTimeFormatter.ofPattern("MMMM",Locale.US)
    fun prefs(c:Context)=c.createDeviceProtectedStorageContext().getSharedPreferences("prayers",0)
    fun city(c:Context)=prefs(c).getString("city",null)?.let { JSONObject(it) }
    fun select(c:Context,item:JSONObject) { prefs(c).edit().putString("city",item.toString()).remove("rows").remove("fetched").remove("moon").commit() }
    fun name(city:JSONObject)=city.getString("city")+", "+city.getString("country_name")
    fun zone(city:JSONObject, date:LocalDate = LocalDate.now()):ZoneOffset {
        var offset=city.getDouble("time_zone")
        val dst=city.optJSONArray("dst_dates")
        if(city.optInt("is_dst_enable")==1 && dst!=null) for(i in 0 until dst.length()) {
            val d=dst.optJSONObject(i)?:continue
            val start=parseDate(d.optString("dst_start_date",d.optString("start_date",d.optString("start"))))
            val end=parseDate(d.optString("dst_end_date",d.optString("end_date",d.optString("end"))))
            if(start!=null && end!=null && date>=start && date<=end) { offset=city.optDouble("dst_time_zone",offset); break }
        }
        return ZoneOffset.ofTotalSeconds((offset*3600).roundToInt())
    }
    private fun parseDate(text:String)=try { LocalDate.parse(text.take(10)) } catch(_:Exception){ null }
    private fun slug(x:String):String { require(x.matches(Regex("[a-zA-Z0-9-]+")));return x }
    fun get(url:String):String {
        val conn=URL(url).openConnection() as HttpsURLConnection
        try { conn.connectTimeout=10000;conn.readTimeout=12000
            conn.setRequestProperty("User-Agent","IslamicPrime/1.1 Android")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }
    private fun records(route:String)=JSONObject(get("$api/$route")).getJSONArray("data")
    private fun JSONArray.items()=(0 until length()).mapNotNull { optJSONObject(it) }.filter { it.optInt("enable",1)==1 }
    fun countries()=records("namazTimingCountires?pageSize=500").items().sortedBy { it.optString("country_name") }
    private fun citiesOf(code:String):List<JSONObject> {
        val path="namazTimingLocation?locale=${slug(code)}&pageSize=2500"
        val result=JSONObject(get("$api/$path")); val data=result.optJSONArray("data")?.items()?:return emptyList()
        val more=if(result.optInt("total_records")>2500) try { records("$path&page=2").items() } catch(_:Exception){ emptyList() } else emptyList()
        return (data+more).filter { it.optString("city_roman_url").isNotBlank() && it.optString("country_roman_url").isNotBlank() }.distinctBy { it.optString("city_roman_url") }.sortedBy { it.optString("city") }
    }
    fun cities(code:String):List<JSONObject> {
        var failure:Exception?=null;var reached=false
        for(v in listOf(code,code.lowercase(Locale.ROOT),code.uppercase(Locale.ROOT)).distinct()) { try { val r=citiesOf(v); reached=true; if(r.isNotEmpty()) return r } catch(e:Exception) { failure=e } }
        if(!reached && failure!=null) throw failure
        return emptyList()
    }
    private fun coord(o:JSONObject,keys:List<String>,limit:Double):Double?=keys.firstNotNullOfOrNull { k->o.opt(k)?.toString()?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && abs(it)<=limit } }
    private fun latOf(o:JSONObject)=coord(o,listOf("lat","latitude","city_lat","city_latitude"),90.0)
    private fun lngOf(o:JSONObject)=coord(o,listOf("lng","lon","long","longitude","city_lng","city_longitude"),180.0)
    fun coords(o:JSONObject):Pair<Double,Double>?{val a=latOf(o)?:return null;val b=lngOf(o)?:return null;return if(a==0.0&&b==0.0) null else a to b}
    fun nearestList(items:List<JSONObject>,lat:Double,lng:Double,limit:Int):List<JSONObject> {
        fun dist(o:JSONObject):Double?{val a=latOf(o)?:return null;val b=lngOf(o)?:return null;if(a==0.0&&b==0.0)return null
            return sin(Math.toRadians(a-lat)/2).pow(2)+cos(Math.toRadians(lat))*cos(Math.toRadians(a))*sin(Math.toRadians(b-lng)/2).pow(2)}
        return items.mapNotNull { o->dist(o)?.let { o to it } }.sortedWith(compareBy<Pair<JSONObject,Double>> { it.second }.thenBy { it.first.optString("city").length }.thenBy { it.first.optString("city_roman_url") }).take(limit).map { it.first }
    }
    fun nearestFrom(items:List<JSONObject>,lat:Double,lng:Double):JSONObject?=nearestList(items,lat,lng,1).firstOrNull()
    fun nearest(code:String,lat:Double,lng:Double):JSONObject?=nearestFrom(cities(code),lat,lng)
    private fun norm(s:String)=java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    fun countryFor(code:String):JSONObject? {
        val all=countries();val c=code.trim()
        val name=runCatching { Locale.Builder().setRegion(c.uppercase(Locale.ROOT)).build().getDisplayCountry(Locale.ENGLISH) }.getOrDefault("")
        return all.firstOrNull { o->listOf("locale","country_code","country_locale","iso","iso2").any { o.optString(it).equals(c,true) } } ?: all.firstOrNull { name.isNotBlank() && norm(it.optString("country_name"))==norm(name) }
    }
    fun resolve(codes:List<String>,lat:Double,lng:Double,names:List<String>):Pair<String,JSONObject?>? {
        for(code in codes) {
            val locale=runCatching { countryFor(code)?.optString("locale") }.getOrNull()?.takeIf { it.isNotBlank() } ?: code
            val catalog=cities(locale).ifEmpty { if(locale!=code) cities(code) else emptyList() }
            if(catalog.isEmpty()) continue
            val near=nearestList(catalog,lat,lng,25)
            val city=near.firstOrNull() ?: matchArea(catalog,names)
            return locale to city
        }
        return null
    }
    fun search(items:List<JSONObject>,key:String,query:String):List<JSONObject> {
        var q=query.trim()
        Regex("(?i)dawateislami\\.net/prayer-times/world/([^/?#]+)(?:/([^/?#]+))?").find(q)?.let { q=it.groupValues[2].ifEmpty { it.groupValues[1] }.removeSuffix("-prayer-times").replace('-',' ') }
        val words=norm(q.replace(Regex("(?i)prayer\\s*times?|namaz\\s*times?"),"")).split(' ').filter { it.isNotEmpty() }
        if(words.isEmpty()) return items
        fun hay(o:JSONObject)=norm(o.optString(key)+" "+o.optString("city_roman_url").replace('-',' ')+" "+o.optString("country_roman_url").replace('-',' '))
        val whole=words.joinToString(" ")
        fun rank(o:JSONObject):Int{val n=norm(o.optString(key));return if(n==whole)0 else if(n.startsWith(whole))1 else 2}
        return items.filter { o->val h=hay(o);words.all { h.contains(it) } }.sortedBy { rank(it) }
    }
    fun matchArea(items:List<JSONObject>,queries:List<String>):JSONObject? {
        fun norm(s:String)=java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
        val q=queries.map(::norm).filter { it.length>=3 }
        return items.filter { val n=norm(it.optString("city")); n.length>=3 && q.any { x->x==n || (n.contains(" ") && " $x ".contains(" $n ")) } }.maxByOrNull { norm(it.optString("city")).length }
    }
    fun verifyCity(city:JSONObject):Boolean=runCatching{val d=today(city);timetable(city,YearMonth.from(d)).has(d.toString())}.getOrDefault(false)
    private fun timetable(city:JSONObject,m:YearMonth):JSONObject {
        val code=slug(city.getString("country_locale"));val own=slug(city.getString("city_roman_url"));val country=slug(city.getString("country_roman_url"));val query="ajax=true&month=${m.format(monthFmt)}&year=${m.year}"
        val parts=own.split('-');val notes=StringBuilder()
        for(town in listOfNotNull(own,if(parts.size>1)parts.last() else null).distinct()) {
            val urls=listOf("$site/share/$code/$town?$query","$site/share/${code.uppercase(Locale.ROOT)}/$town?$query","$site/world/$country/$town-prayer-times").distinct()
            var best:JSONObject?=null
            for(url in urls){
                val html=try{get(url)}catch(e:Exception){notes.append("\n$url -> ${e.javaClass.simpleName}: ${e.message}");continue}
                val r=try{parse(html,m)}catch(e:Exception){notes.append("\n$url -> no timetable rows in ${html.length} characters: ${html.take(150).replace(Regex("\\s+")," ")}");continue}
                if(r.length()==m.lengthOfMonth())return r;if(best==null||r.length()>best.length())best=r
            }
            if(best!=null)return best
        }
        error("No dated timetable rows from Dawat-e-Islami for $m ($own)"+notes.toString().take(900))
    }
    fun nextPrayer(c:Context,city:JSONObject,now:Instant):Pair<Int,ZonedDateTime>? {
        val d=today(city);val data=rows(c);val shafi=prefs(c).getBoolean("shafi",false)
        return (0L..2L).flatMap { delta->val day=d.plusDays(delta);val row=data.optJSONArray(day.toString())?:return@flatMap emptyList();names.indices.map { i-> i to day.atStartOfDay().plusSeconds(second(row,i,shafi).toLong()).atZone(zone(city,day)) } }.filter{it.second.toInstant()>now}.minByOrNull{it.second.toInstant()}
    }
    fun source(city:JSONObject)="$site/world/${slug(city.getString("country_roman_url"))}/${slug(city.getString("city_roman_url"))}-prayer-times"
    private val timeFormats=listOf("hh:mm:ss a","h:mm:ss a","hh:mm a","h:mm a","HH:mm:ss","HH:mm").map{DateTimeFormatter.ofPattern(it,Locale.US)}
    private fun time(x:String):Int{val v=x.trim().uppercase(Locale.US);for(f in timeFormats)try{return LocalTime.parse(v,f).toSecondOfDay()}catch(_:Exception){};throw IllegalArgumentException("Unreadable time")}
    fun parse(html:String,month:YearMonth):JSONObject {
        fun text(s:String)=s.replace(Regex("<[^>]+>"),"").replace("&nbsp;"," ").replace(Regex("\\s+")," ").trim()
        val tags=Regex("(?is)<tr\\b[^>]*>(.*?)</tr>").findAll(html)
        val result=JSONObject()
        for(row in tags) {
            val parts=Regex("(?is)<t[dh]\\b[^>]*>(.*?)</t[dh]>").findAll(row.groupValues[1]).map { text(it.groupValues[1]) }.toList()
            val day=parts.firstOrNull()?.toIntOrNull() ?: continue
            if(parts.size!=10 || day !in 1..month.lengthOfMonth()) continue
            val indices=listOf(1,4,5,6,7,8,9)
            try { result.put(month.atDay(day).toString(),JSONArray(indices.map { time(parts[it]) })) } catch(_:Exception) { }
        }
        require(result.length()>0) { "No dated timetable rows from Dawat-e-Islami for $month" }
        return result
    }
    fun today(city:JSONObject)=LocalDate.now(zone(city))
    fun rows(c:Context)=JSONObject(prefs(c).getString("rows","{}") ?: "{}")
    @Synchronized fun refresh(c:Context,force:Boolean=false) {
        val city=city(c)?:return; val p=prefs(c);val day=today(city)
        if(!force && p.getString("fetched",null)==day.toString() && rows(c).has(day.toString())) return
        val month=YearMonth.from(day);val code=slug(city.getString("country_locale"))
        val table=rows(c)
        fun fetch(m:YearMonth):JSONObject {
            try { return timetable(city,m) } catch(e:Exception) { Diagnostics.error(c,"Timetable for ${city.optString("city_roman_url")} unavailable, trying nearby cities",e) }
            val lat=latOf(city);val lng=lngOf(city)
            if(lat==null||lng==null) error("Selected city has no coordinates for a nearby timetable")
            val near=nearestList(cities(city.getString("country_locale")),lat,lng,12).filter{it.optString("city_roman_url")!=city.optString("city_roman_url")}
            for(other in near) { try { val r=timetable(other,m);Diagnostics.error(c,"Azan times for ${city.optString("city_roman_url")} are taken from the nearest listed city ${other.optString("city_roman_url")}");return r } catch(_:Exception) { } }
            error("No timetable from Dawat-e-Islami for ${city.optString("city_roman_url")} or ${near.size} nearby cities")
        }
        fun merge(o:JSONObject) { o.keys().forEach { table.put(it,o.get(it)) } }
        merge(fetch(month))
        if(day.dayOfMonth >= month.lengthOfMonth()-1) try { merge(fetch(month.plusMonths(1))) } catch(e:Exception){ Diagnostics.error(c,"Next month timetable",e) }
        val moon=try { records("moonsight/$code").optJSONObject(0) } catch(e:Exception){ Diagnostics.error(c,"Moon sighting",e);null }
        if(city(c)?.toString()!=city.toString())return
        val edit=p.edit().putString("rows",table.toString()).putString("fetched",day.toString())
        if(moon!=null) edit.putString("moon",moon.toString())
        edit.commit()
        PrayerAlarms.refresh(c)
    }
    private val hijriNames=listOf("Muharram-ul-Haram","Safar-ul-Muzaffar","Rabi-ul-Awwal","Rabi-ul-Aakhir","Jumada-Al-Ula","Jumada-Al-Ukhra","Rajab-ul-Murajjab","Shaban-ul-Moazzam","Ramadan-ul-Mubarak","Shawwal-ul-Mukarram","Zul-Qadah","Zul-Hijja")
    fun hijri(c:Context,date:LocalDate):String? = try {
        val m=JSONObject(prefs(c).getString("moon","{}")?:"{}");val anchor=LocalDate.parse(m.getString("current_moonsight_date"));val y=m.getInt("islamic_year");val n=m.getInt("islamic_month")
        val lengths=calendar(c);val month=(y-1356)*12+n-1
        val expected=lengths[month]
        val day=(date.toEpochDay()+40587L+expected-(anchor.toEpochDay()+40587L)).toInt()
        val ix=lengths.binarySearch(day).let { if(it<0) -it-2 else it }
        require(ix in 0 until lengths.lastIndex)
        "${day-lengths[ix]+1} ${hijriNames[ix%12]} ${1356+ix/12} Hijri"
    } catch(_:Exception){ null }
    @Volatile private var monthStarts:IntArray?=null
    private fun calendar(c:Context):IntArray {
        monthStarts?.let{return it}
        val lengths=c.assets.open("source_hijri_lengths.txt").bufferedReader().use { it.readText().trim().split(',') }
        val starts=IntArray(lengths.size+1); starts[0]=28607
        for(i in lengths.indices)starts[i+1]=starts[i]+lengths[i].toInt()
        monthStarts=starts;return starts
    }
    fun second(row:JSONArray,i:Int,shafi:Boolean)=row.getInt(when(i){0->0;1->1;2->if(shafi)2 else 3;3->4;else->if(shafi)5 else 6})
}
