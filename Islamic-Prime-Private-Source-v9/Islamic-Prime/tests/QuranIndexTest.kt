package com.abrothers.islamicprime
import java.io.File
import java.util.zip.ZipFile
import org.json.*
fun main(args:Array<String>){
 val root=File(args[0]);val x=QuranIndex.Index(JSONObject(File(root,"quran-index.json").readText()));check(x.suras.size==114);check(x.paras.size==30);check(x.verses.size==6236)
 check(x.verses[x.paras[0].start].toString()=="1:1");check(x.verses[x.paras[0].end].toString()=="2:141");check(x.verses[x.paras[29].start].toString()=="78:1");check(x.verses.last().file=="114006.mp3")
 for((a,b) in x.paras.zipWithNext())check(a.end+1==b.start)
 val cat=JSONArray(File(root,"qari-catalog.json").readText());val sz=JSONObject(File(root,"qari-sizes.json").readText());check(cat.length()==79);check((0 until cat.length()).all{sz.has(cat.getJSONObject(it).getString("subfolder"))})
 val groups=IntArray(11);ZipFile(args[1]).use{z->z.entries().asSequence().forEach{e->val m=Regex("raw/([a-k])[0-9]{3}\\.mp3").matchEntire(e.name);if(m!=null){check(e.size>0);groups[m.groupValues[1][0]-'a']++}}};check(groups.sum()==933);check(groups.all{it>0})
 println("PASS: 114 Surahs, 6236 ayat, 30 contiguous Para, 79 EveryAyah variants, and 933 numbered Qaida audio entries across 11 takhtiyan")
}
