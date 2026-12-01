package com.abrothers.islamicprime
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
fun main(args:Array<String>){
 val root=File(args[0]);val x=QuranIndex.Index(JSONObject(File(root,"quran-index.json").readText()))
 val starts="001001 002142 002253 003092 004024 004148 005083 006111 007088 008041 009094 011006 012053 015002 017001 018075 021001 023001 025021 027060 029045 033031 036022 039032 041047 046001 051031 058001 067001 078001".split(' ')
 val ends="002141 002252 003091 004023 004147 005082 006110 007087 008040 009093 011005 012052 015001 016128 018074 020135 022078 025020 027059 029044 033030 036021 039031 041046 045037 051030 057029 066012 077050 114006".split(' ')
 check(x.paras.map{x.verses[it.start].file.removeSuffix(".mp3")}==starts);check(x.paras.map{x.verses[it.end].file.removeSuffix(".mp3")}==ends)
 check(ClockCore.voices.size==3)
 for(v in ClockCore.voices) for(h in 0..23)for(m in 0..59) for(fmt in listOf(true,false)) for(f in ClockCore.clips(h,m,fmt,v)) if(!f.startsWith("urdu:"))check(File(root,f).length()>0){"Missing $f"}
 val data=JSONObject(File(args[2]).readText()).getJSONArray("data"); val items=(0 until data.length()).map{data.getJSONObject(it)}
 check(PrayerData.nearestFrom(items,31.49863,73.26782)?.getString("city_roman_url")=="khurianwala-faisalabad")
 ZipFile(args[1]).use{z->val files=z.entries().asSequence().map{it.name.substringAfterLast('/')}.toList();check(('a'..'v').all{g->files.any{it.matches(Regex("$g[0-9]{3}\\.mp3"))}});check(files.count{it.matches(Regex("[a-z]{1,2}[0-9]{3}\\.mp3"))}==1656)}
 println("PASS: 30 exact Para boundaries, 43,200 time/voice/format paths, Khurianwala catalog coordinates, 1,656 Qaida ZIP entries")
}
