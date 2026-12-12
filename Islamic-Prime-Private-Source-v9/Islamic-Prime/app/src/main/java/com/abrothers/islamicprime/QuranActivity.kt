package com.abrothers.islamicprime
import android.app.*
import android.media.MediaPlayer
import android.os.*
import android.widget.*
import org.json.*
import java.io.*
import java.net.*
import java.util.Locale
import java.util.concurrent.Executors
internal object QuranIndex {
    data class Verse(val sura:Int,val aya:Int){val file get()=String.format(Locale.US,"%03d%03d.mp3",sura,aya);override fun toString()="$sura:$aya"}
    data class Part(val name:String,val start:Int,val end:Int)
    class Index(j:JSONObject){
        val verses=mutableListOf<Verse>();val suras=mutableListOf<Part>();val paras=mutableListOf<Part>()
        init { val s=j.getJSONArray("s");for(i in 0 until s.length()){val a=s.getJSONArray(i);val start=verses.size;for(n in 1..a.getInt(1))verses.add(Verse(i+1,n));suras.add(Part(a.getString(0),start,verses.lastIndex))}
            val codes="001001 002142 002253 003092 004024 004148 005083 006111 007088 008041 009094 011006 012053 015002 017001 018075 021001 023001 025021 027060 029045 033031 036022 039032 041047 046001 051031 058001 067001 078001".split(" ");val starts=codes.map { suras[it.take(3).toInt()-1].start+it.takeLast(3).toInt()-1 };for(i in starts.indices)paras.add(Part("Para ${i+1}",starts[i],(starts.getOrNull(i+1)?:verses.size)-1)) }
    }
}
open class QuranActivity:HubPage(){
    private val h=Handler(Looper.getMainLooper())
    private val p by lazy{getSharedPreferences("quran",0)}
    private val idx by lazy{QuranIndex.Index(JSONObject(asset("quran-index.json")))}
    private val sizes by lazy{JSONObject(asset("qari-sizes.json"))}
    private val root by lazy{File(filesDir,"quran_private").apply{mkdirs()}}
    private var media:MediaPlayer?=null
    private var prepared=false;private var paused=false;private var repeat=false
    private var mode="";private var part=0;private var verse=0;private var selectedSurah=0
    private var qari="";private var translator="";private var translating=false
    private val entries by lazy{val a=JSONArray(asset("qari-catalog.json"));(0 until a.length()).map{a.getJSONObject(it)}.sortedBy{it.optString("name").trimStart('(').lowercase(Locale.ROOT)}}
    private fun isTranslation(q:String)=q.startsWith("translations/")||q.startsWith("English/")||q.startsWith("MultiLanguage/")
    private fun translationLanguage(q:String)=when{q.startsWith("English/")||q.startsWith("MultiLanguage/")->"English";q.contains("urdu",true)->"Urdu";q.contains("Makarem",true)||q.contains("Fooladvand",true)->"Persian";q.contains("azerbaijani",true)->"Azerbaijani";q.contains("korkut",true)->"Bosnian";else->q}
    private fun enabled()=getSharedPreferences("hub",0).getBoolean("translation",false)
    private fun archive(q:String)=File(dir(q),"audio.zip")
    private val entryMaps=java.util.concurrent.ConcurrentHashMap<String,Map<String,String>>()
    private fun names(f:File)=entryMaps.getOrPut(f.path){java.util.zip.ZipFile(f).use{z->z.entries().asSequence().filter{!it.isDirectory}.associate{it.name.substringAfterLast('/') to it.name}}}
    private fun source(f:File,key:String):android.media.MediaDataSource {val entry=names(f)[key]?:error("Audio entry missing");val bytes=java.util.zip.ZipFile(f).use{z->val e=z.getEntry(entry)?:error("Audio entry missing");require(e.size in 1..50000000);z.getInputStream(e).use{it.readBytes()}};return bytesSource(bytes)}
    private fun bytesSource(bytes:ByteArray)=object:android.media.MediaDataSource(){override fun getSize()=bytes.size.toLong();override fun close(){};override fun readAt(position:Long,buffer:ByteArray,offset:Int,size:Int):Int{if(position<0||position>=bytes.size)return -1;val n=minOf(size,bytes.size-position.toInt());System.arraycopy(bytes,position.toInt(),buffer,offset,n);return n}}
    private fun loadVerse(at:Int=0,auto:Boolean=true){val q=if(translating) translator else qari;if(online){val url=reciterUrl(q)+idx.verses[verse].file;load(File("online"),at,auto,url=url);if(!translating&&translator.isNotEmpty())warm(reciterUrl(translator)+idx.verses[verse].file);if(verse<current().end||isAuto())idx.verses.getOrNull(verse+1)?.let{warm(reciterUrl(qari)+it.file)};return};val z=archive(q);if(z.isFile)load(z,at,auto,idx.verses[verse].file)else load(File(dir(q),idx.verses[verse].file),at,auto)}
    private var playerEpoch=0;private var resetAfter=false
    private var duration:TextView?=null;private var track:SeekBar?=null;private var playBtn:Button?=null
    private var dragging=false
    private var timeline:LongArray?=null
    private var leadTimes=LongArray(0)
    @Volatile private var timelineGeneration=0
    private val durations=Executors.newSingleThreadExecutor()
    private val tick=object:Runnable{override fun run(){update();h.postDelayed(this,500)}}
    private var online=false
    private var external=emptyList<Pair<String,String>>();private var externalIndex=0;private var externalScope="";private var externalReturn:(()->Unit)?=null
    private val buffer=Executors.newFixedThreadPool(2)
    private val buffering=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun onlineFile(url:String)=File(cacheDir,"ayah-"+java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){"%02x".format(it)})
    private fun warm(url:String){val f=onlineFile(url);if(f.isFile||!buffering.add(url))return;buffer.execute{val temp=File(f.path+".part");try{transfer(url,temp,{Thread.currentThread().isInterrupted},8000000);temp.renameTo(f);cacheDir.listFiles()?.filter{it.name.startsWith("ayah-")&&!it.name.endsWith(".part")}?.sortedByDescending{it.lastModified()}?.drop(24)?.forEach{it.delete()}}catch(_:Exception){}finally{temp.delete();buffering.remove(url)}}}
    companion object {
        private fun translated(id:String)=id.startsWith("translations/")||id.startsWith("English/")||id.startsWith("MultiLanguage/")
        fun selectOnline(a:Activity,tr:Boolean,done:()->Unit={}){val data=JSONArray(a.assets.open("qari-catalog.json").bufferedReader().use{it.readText()});val list=(0 until data.length()).map{data.getJSONObject(it)}.filter{translated(it.getString("subfolder"))==tr}.sortedBy{it.getString("name").trimStart('(').lowercase(Locale.ROOT)};AlertDialog.Builder(a).setTitle(if(tr)"Select Online Translator" else "Select Online Qari").setItems(list.map{it.getString("name")+" "+it.optString("bitrate")}.toTypedArray()){_,i->a.getSharedPreferences("quran",0).edit().putString(if(tr)"onlineTranslator" else "onlineQari",list[i].getString("subfolder")).apply();done()}.setNegativeButton("Cancel",null).show()}
        private val io=Executors.newSingleThreadExecutor();@Volatile private var downloading=false
        private const val QAIDA="https://drive.usercontent.google.com/download?id=1Rmfhu_yFT-v4eMAAfW3c93jIdukvl-Vl&export=download&confirm=t"
    }
    override fun onCreate(b:Bundle?){super.onCreate(b);online=p.getBoolean("online",false);home();h.post(tick)}
    private fun asset(name:String)=assets.open(name).bufferedReader().use{it.readText()}
    private var rukuPara=0;private var rukuStart=0;private var rukuEnd=0;private var rukuTitle="";private var titleView:TextView?=null
    private val rukus by lazy{val a=JSONArray(asset("ruku.json"));(0 until a.length()).map{i->val r=a.getJSONArray(i);(0 until r.length()).map{val t=r.getJSONArray(it);Triple(t.getInt(0),t.getInt(1),t.getInt(2))}}}
    private fun rukuLabel(para:Int,i:Int):String{val r=rukus[para][i];return "Para ${para+1} Ruku ${i+1}\n${idx.suras[r.first-1].name} Ayat ${r.second} to ${r.third}"}
    private fun pickRuku(i:Int){val r=rukus[rukuPara][i];rukuStart=idx.suras[r.first-1].start+r.second-1;rukuEnd=idx.suras[r.first-1].start+r.third-1;rukuTitle=rukuLabel(rukuPara,i).replace('\n',' ')}
    private fun rukuBrowse(){
        val full=p.getString("qari","").orEmpty()
        qari=if(!online&&full.isNotBlank()&&saved(full))full else p.getString("onlineQari","").orEmpty()
        if(qari.isBlank()){selectOnline(this,false){rukuBrowse()};return}
        val fullTranslator=p.getString("translator","").orEmpty()
        translator=if(!enabled())"" else if(!online&&qari==full&&fullTranslator.isNotBlank()&&saved(fullTranslator))fullTranslator else p.getString("onlineTranslator","").orEmpty()
        if(enabled()&&translator.isBlank()){selectOnline(this,true){rukuBrowse()};return}
        rukuParas()
    }
    private fun rukuParas(){searchable("Ruku",idx.paras.indices.map{"${idx.paras[it].name}\n${rukus[it].size} Ruku"}){openPara(it)}}
    private fun rukuList(para:Int){rukuPara=para;searchable("Para ${para+1} Ruku",rukus[para].indices.map{rukuLabel(para,it)},onCancel={rukuParas()}){open("ruku",it)}}
    private fun have(q:String,v:QuranIndex.Verse):Boolean{val z=archive(q);return if(z.isFile)names(z).containsKey(v.file) else File(dir(q),v.file).isFile}
    private fun openPara(para:Int){
        rukuPara=para
        if(online){rukuList(para);return}
        val verses=rukus[para].flatMap{r->(r.second..r.third).map{idx.verses[idx.suras[r.first-1].start+it-1]}}
        val missing=listOf(qari,translator).filter{it.isNotBlank()}.flatMap{q->verses.filter{!have(q,it)}.map{v->q to v.file}}
        if(missing.isEmpty()){rukuList(para);return}
        AlertDialog.Builder(this).setTitle("Download").setMessage("Download ${rukus[para].size} rukus of Para ${para+1}?").setPositiveButton("Download"){_,_->downloadFiles("Downloading Para ${para+1} rukus",missing){rukuList(para)}}.setNegativeButton("Cancel"){_,_->rukuParas()}.setOnCancelListener{rukuParas()}.show()
    }
    private fun downloadFiles(title:String,missing:List<Pair<String,String>>,done:()->Unit){
        val estimate=java.util.concurrent.atomic.AtomicLong(0)
        task(title,{stop,report->
            require(root.usableSpace>200000000L){"Not enough storage"}
            var bytes=0L
            missing.forEachIndexed{i,m->if(stop())throw InterruptedIOException("Canceled");val target=File(dir(m.first),m.second);val temp=File(target.path+".part");try{transfer(reciterUrl(m.first)+m.second,temp,stop,50000000L);check(temp.renameTo(target))}finally{temp.delete()};bytes+=target.length();estimate.set(bytes*missing.size/(i+1));report(bytes,((i+1)*100/missing.size).coerceIn(0,100))}
        },done,0,{estimate.get()})
    }
    private fun downloadRange(q:JSONObject,t:JSONObject?,label:String,range:IntRange){
        val ids=listOfNotNull(q.getString("subfolder"),t?.getString("subfolder"))
        val missing=ids.flatMap{id->range.map{idx.verses[it]}.filter{!have(id,it)}.map{v->id to v.file}}
        val e=p.edit().putString("qari",ids[0]).putString("qariName",q.getString("name"));if(t!=null)e.putString("translator",t.getString("subfolder"));e.apply()
        if(missing.isEmpty()){Toast.makeText(this,"$label is already downloaded",Toast.LENGTH_SHORT).show();return}
        downloadFiles("Downloading $label",missing){home()}
    }
    private fun downloadScope(q:JSONObject,t:JSONObject?){
        fun go(label:String,range:IntRange)=downloadRange(q,t,label,range)
        AlertDialog.Builder(this).setTitle("Download").setItems(arrayOf("Para","Surah","Ayat","Full Quran")){_,w->when(w){
            0->searchable("Download Para",idx.paras.map{it.name}){i->go(idx.paras[i].name,idx.paras[i].start..idx.paras[i].end)}
            1->searchable("Download Surah",idx.suras.map{it.name}){i->go(idx.suras[i].name,idx.suras[i].start..idx.suras[i].end)}
            2->searchable("Download Ayat",idx.suras.map{it.name}){s->val su=idx.suras[s];searchable("${su.name} Ayat",(1..su.end-su.start+1).map{"Ayat $it"}){a->go("${su.name} Ayat ${a+1}",(su.start+a)..(su.start+a))}}
            else->downloadSets(q,t)}}.setNegativeButton("Cancel",null).show()
    }
    protected open fun home(){timelineGeneration++;timeline=null;release();mode="";page();label("Quran Majeed",25)
        label(if(online)"Online Mode" else "Offline Mode");button(if(online)"Offline Mode, Tap to switch" else "Online Mode, Tap to switch"){online=!online;p.edit().putBoolean("online",online).apply();home()}
        if(!online)button("Download"){downloadMenu()};if(online||qaArchive().isFile)button("Noorani Qaida"){qaida()}
        button("Para"){browse("para")};button("Surah"){browse("surah")};button("Ayat"){browse("ayat")};button("Ruku"){rukuBrowse()};button("Tafsir"){tafsir()};savedButtons(""){home()};button("Delete"){deleteAudio()}}
    private val taf by lazy{val a=JSONArray(asset("tafsir.json"));(0 until a.length()).map{a.getJSONObject(it)}}
    private fun tafDir()=File(root,"tafsir")
    private fun tafSource(x:JSONObject):String{val id=x.getString("id");return if(online)"https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t" else File(tafDir(),"$id.mp3").absolutePath}
    private val sortedTaf by lazy{taf.sortedWith(compareBy<JSONObject>{it.getInt("n")}.thenBy{it.getInt("part")})}
    private fun tafTitle(x:JSONObject):String{val n=x.getInt("n");val name=idx.suras[n-1].name;return "%d %s%s".format(Locale.US,n,name,if(taf.count{it.getInt("n")==n}>1)" Part ${x.getInt("part")}" else "")}
    private var tafScroll=0
    private fun tafNorm(x:String)=x.lowercase(Locale.ROOT).filter{it.isLetterOrDigit()}
    private fun tafFind(q:String):Int{val n=q.toIntOrNull();if(n!=null)return sortedTaf.indexOfFirst{it.getInt("n")==n};val k=tafNorm(q);if(k.isEmpty())return -1
        return sortedTaf.indexOfFirst{tafNorm(idx.suras[it.getInt("n")-1].name).contains(k)||tafNorm(it.optString("title").split(" l "," _ ","(")[0]).contains(k)}}
    private fun tafsir(){release();mode="tafsirList";page();label("Tafsir",25);val scope=if(online)"tafsirOnline" else "tafsirOffline"
        savedButtons(scope){tafsir()};if(!online)button("Download Full Tafsir"){downloadTafsir(sortedTaf)}
        val rows=sortedTaf.map{x->button(tafTitle(x)){tafScroll=(content.parent as ScrollView).scrollY;startTaf(x)}}
        val search=Button(this).apply{text="Search";isAllCaps=false;setOnClickListener{val field=EditText(this@QuranActivity).apply{hint="Surah name or number"};AlertDialog.Builder(this@QuranActivity).setTitle("Search Tafsir").setView(field).setPositiveButton("Search"){_,_->val q=field.text.toString().trim();val i=tafFind(q);rows.getOrNull(i)?.let{v->val sc=content.parent as ScrollView;sc.post{sc.scrollTo(0,v.top)};v.postDelayed({v.isFocusableInTouchMode=true;v.requestFocus();v.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null);v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)},350)}?:Toast.makeText(this@QuranActivity,"Surah not found",Toast.LENGTH_SHORT).show()}.setNegativeButton("Cancel",null).show()}};content.addView(search,if(online)2 else 3);(content.parent as ScrollView).let{it.post{it.scrollTo(0,tafScroll)}}
    }
    private fun startTaf(x:JSONObject){if(!online&&!File(tafSource(x)).isFile){downloadTafsir(sortedTaf.filter{it.getInt("n")==x.getInt("n")}){startTaf(x)};return};val queue=sortedTaf.map{tafTitle(it) to tafSource(it)};playExternal(if(online)"tafsirOnline" else "tafsirOffline",queue,sortedTaf.indexOf(x)){tafsir()}}
    private fun downloadTafsir(set:List<JSONObject>,done:()->Unit={tafsir()}){val dir=tafDir();dir.mkdirs();val total=set.sumOf{it.optLong("bytes")};val title=if(set.size==taf.size)"Download Full Tafsir" else "Download this Surah";AlertDialog.Builder(this).setTitle(title).setMessage("${set.size} audio files, ${mb(total)}").setNegativeButton("Cancel",null).setPositiveButton("Download"){_,_->task("Downloading Tafsir",{stop,report->var count=0L;require(dir.usableSpace>set.filter{!File(dir,it.getString("id")+".mp3").isFile}.sumOf{it.optLong("bytes")}+100000000L){"Not enough storage"};for(x in set){if(stop())throw InterruptedIOException();val id=x.getString("id");val f=File(dir,"$id.mp3");val length=x.getLong("bytes");if(!f.isFile){val tmp=File(dir,"$id.part");try{transfer("https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t",tmp,stop,length){report(count+it,((count+it)*100/total).toInt().coerceAtMost(99))};check(tmp.length()==length&&tmp.renameTo(f))}finally{tmp.delete()}};count+=f.length()};report(count,100)},done,total)}.show()}
    protected fun playExternal(scope:String,tracks:List<Pair<String,String>>,i:Int,offset:Int=0,back:()->Unit){if(i !in tracks.indices)return;timelineGeneration++;timeline=null;mode="external";external=tracks;externalIndex=i;externalScope=scope;externalReturn=back;val (title,path)=tracks[i];if(scope=="tafsirOffline"&&!File(path).isFile){val item=sortedTaf.firstOrNull{tafSource(it)==path}?:return;downloadTafsir(sortedTaf.filter{it.getInt("n")==item.getInt("n")}){playExternal(scope,tracks,i,offset,back)};return};player(title);if(scope.startsWith("qaida")){load(qaArchive(),offset,true,key=path,qaOnline=scope=="qaidaOnline");return};load(File(path),offset,true,url=path.takeIf{it.startsWith("https://")},assetPath=path.takeIf{it.startsWith("devotional/")})}
    protected fun savedButtons(scope:String,back:()->Unit){val row=LinearLayout(this);content.addView(row);listOf(false,true).forEach{fav->row.addView(Button(this).apply{text=if(fav)"Favorites" else "Bookmark";isAllCaps=false;setOnClickListener{savedList(scope,fav,back)}},LinearLayout.LayoutParams(0,-2,1f))}}
    private fun savedKey(scope:String,fav:Boolean)=(if(fav)"favorites" else "marks")+(if(scope.isEmpty())"" else ":$scope")
    private fun savedList(scope:String,fav:Boolean,back:()->Unit){val kind=if(fav)"Favorites" else "Bookmark";val key=savedKey(scope,fav);val a=JSONArray(p.getString(key,"[]"));if(a.length()==0){Toast.makeText(this,"No ${kind.lowercase()} saved",Toast.LENGTH_SHORT).show();return}
        val rows=(a.length()-1 downTo 0).map{a.getJSONObject(it)};val d=AlertDialog.Builder(this).setTitle(kind).setItems(rows.map{it.getString("title")+if(fav)"" else "  "+formatTime(it.optInt("at"))}.toTypedArray()){_,i->val m=rows[i];val at=if(fav)0 else m.optInt("at");if(scope.isNotEmpty()){val t=m.getJSONArray("tracks");val saved=(0 until t.length()).map{val pair=t.getJSONArray(it);pair.getString(0) to pair.getString(1)};val i=m.getInt("i");if(scope.startsWith("tafsir")){val all=sortedTaf.map{tafTitle(it) to tafSource(it)};val found=all.indexOfFirst{it.second==saved.getOrNull(i)?.second};if(found>=0)playExternal(scope,all,found,at,back)else playExternal(scope,saved,i,at,back)}else playExternal(scope,saved,i,at,back)}else{qari=m.getString("qari");online=m.optBoolean("online");translator=m.optString("translator").takeIf{enabled()&&it.isNotBlank()&&(online||saved(it))}?:"";if(online||saved(qari)||m.getString("mode")=="ruku"){if(m.getString("mode")=="ruku")rukuPara=m.optInt("rp");open(m.getString("mode"),m.getInt("part"),if(fav)-1 else m.getInt("verse"),at,!fav&&m.optBoolean("translated"))}else downloadMenu()}}.setNegativeButton("Cancel",null).show()
        d.listView.setOnItemLongClickListener{_,_,i,_->val index=a.length()-1-i;AlertDialog.Builder(this).setMessage("Remove ${rows[i].getString("title")}?").setPositiveButton("Remove"){_,_->a.remove(index);p.edit().putString(key,a.toString()).apply();d.dismiss();savedList(scope,fav,back)}.setNegativeButton("Cancel",null).show();true}
    }
    private fun backFromPlayer(){val m=mode;val at=part;release();if(m=="external")externalReturn?.invoke()?:home() else {home();when(m){"ayat"->ayatList(m,idx.verses[at].sura-1);"ruku"->rukuList(rukuPara);else->browseList(m)}}}
    protected fun playerShowing()=mode in listOf("external","para","surah","ayat")
    protected fun releaseExternal(){release();mode=""}
    private fun isAuto()=getSharedPreferences("hub",0).getBoolean("autoplay",false)
    private fun choose(title:String,options:List<String>,action:(Int)->Unit){AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()){_,i->action(i)}.setNegativeButton("Cancel",null).show()}
    private fun downloadMenu(){
        var q:JSONObject?=null
        var t=entries.firstOrNull{it.optString("subfolder")==p.getString("translator",null)}?:entries.firstOrNull{val id=it.getString("subfolder");isTranslation(id)&&saved(id)}
        val v=LinearLayout(this).apply{orientation=1}
        val qa=Button(this).apply{text="Noorani Qaida";setOnClickListener{confirmQaida()}};v.addView(qa)
        val qb=Button(this).apply{text=q?.optString("name")?:"Select a Qari"};v.addView(qb)
        val tb=Button(this).apply{text=t?.optString("name")?:"Select Translator"};if(enabled())v.addView(tb)
        qb.setOnClickListener{catalog(false){q=it;qb.text=it.optString("name")}}
        tb.setOnClickListener{catalog(true){t=it;tb.text=it.optString("name")}}
        val d=AlertDialog.Builder(this).setTitle("Download").setView(v).setPositiveButton("Download",null).setNegativeButton("Cancel",null).show()
        d.getButton(-1).setOnClickListener{val rec=q;if(rec==null){qb.error="Select a Qari";return@setOnClickListener};if(enabled()&&t==null){tb.error="Select Translator";return@setOnClickListener};d.dismiss();downloadScope(rec,if(enabled())t else null)}
    }
    private fun mb(b:Long)=if(b<=0)"Size not published" else String.format(Locale.US,"%.1f MB",b/1000000.0)
    private fun dir(q:String)=File(root,"recitations/"+android.net.Uri.encode(q))
    private fun reciterUrl(q:String)= "https://everyayah.com/data/"+q.split('/').joinToString("/"){android.net.Uri.encode(it)}+"/"
    private fun published(q:String):Long{val m=sizes.optJSONObject(q);return m?.optJSONArray("zip")?.optLong(1)?.takeIf{it>10000}?:m?.optLong("bytes")?:0}
    private fun catalog(tr:Boolean,callback:(JSONObject)->Unit){val list=entries.filter{isTranslation(it.getString("subfolder"))==tr};choose(if(tr)"Select Translator" else "Select a Qari",list.map{val id=it.getString("subfolder");val rate=it.optString("bitrate");val n=rate.filter(Char::isDigit).toIntOrNull()?:0;"${if(tr)translationLanguage(id)+"  " else ""}${it.optString("name")}  ${if(n>=128)"High" else if(n>=48)"Medium" else "Low"} $rate  ${mb(published(it.getString("subfolder")))}"}){callback(list[it])}}
    private fun saved(q:String)=archive(q).isFile||File(dir(q),".ready").isFile||dir(q).list()?.any{it.endsWith(".mp3")}==true
    private fun needDownload(item:QuranIndex.Part,translated:Boolean,retry:()->Unit):Boolean{
        val ids=listOf(qari)+(if(translated&&translator.isNotBlank())listOf(translator) else emptyList())
        val missing=ids.flatMap{q->(item.start..item.end).map{idx.verses[it]}.filter{!have(q,it)}.map{v->q to v.file}}
        if(missing.isEmpty())return false
        AlertDialog.Builder(this).setTitle("Download").setMessage("${item.name} is not downloaded. Download it now?").setPositiveButton("Download"){_,_->downloadFiles("Downloading ${item.name}",missing,retry)}.setNegativeButton("Cancel",null).show()
        return true
    }
    private fun chooseOffline(m:String){
        val reciters=entries.filter{!isTranslation(it.getString("subfolder"))}
        choose("Select Qari",reciters.map{it.getString("name")}){i->
            qari=reciters[i].getString("subfolder");p.edit().putString("qari",qari).putString("qariName",reciters[i].getString("name")).apply()
            if(enabled()){val speakers=entries.filter{isTranslation(it.getString("subfolder"))};choose("Select Translator",speakers.map{it.getString("name")}){j->translator=speakers[j].getString("subfolder");p.edit().putString("translator",translator).apply();browseList(m)}}else{translator="";browseList(m)}
        }
    }
    private fun removeVerses(q:String,r:IntRange){release();r.forEach{File(dir(q),idx.verses[it].file).delete()};if(dir(q).list()?.none{it.endsWith(".mp3")}==true)dir(q).deleteRecursively()}
    private fun deleteAudio(){
        class Choice(val label:String,val remove:()->Unit)
        val choices=ArrayList<Choice>()
        for(e in entries){
            val q=e.getString("subfolder");val name=e.getString("name")
            if(archive(q).isFile||File(dir(q),".ready").isFile){choices.add(Choice("Full Quran by $name"){release();entryMaps.remove(archive(q).path);dir(q).deleteRecursively()});continue}
            val files=dir(q).list()?.toHashSet()?:continue
            if(files.none{it.endsWith(".mp3")})continue
            val has={v:Int->idx.verses[v].file in files}
            val covered=BooleanArray(idx.verses.size)
            for(pt in idx.paras)if((pt.start..pt.end).all(has)){(pt.start..pt.end).forEach{covered[it]=true};choices.add(Choice("${pt.name} by $name"){removeVerses(q,pt.start..pt.end)})}
            for(su in idx.suras)if((su.start..su.end).all(has)){(su.start..su.end).forEach{covered[it]=true};choices.add(Choice("Surah ${su.name} by $name"){removeVerses(q,su.start..su.end)})}
            for(su in idx.suras){var v=su.start;while(v<=su.end){if(has(v)&&!covered[v]){val a=v;while(v+1<=su.end&&has(v+1)&&!covered[v+1])v++;val b=v;choices.add(Choice("Surah ${su.name} Ayat ${a-su.start+1}"+(if(b>a)" to ${b-su.start+1}" else "")+" by $name"){removeVerses(q,a..b)})};v++}}
        }
        for(x in sortedTaf.filter{File(tafDir(),it.getString("id")+".mp3").isFile})choices.add(Choice(tafTitle(x)){File(tafDir(),x.getString("id")+".mp3").delete()})
        if(choices.isEmpty()){Toast.makeText(this,"Nothing is downloaded",Toast.LENGTH_SHORT).show();return}
        choose("Delete downloaded audio",choices.map{it.label}){i->AlertDialog.Builder(this).setMessage("Delete ${choices[i].label}").setPositiveButton("Delete"){_,_->choices[i].remove();home()}.setNegativeButton("Cancel",null).show()}
    }
    private fun conn(url:String)= (URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=15000;readTimeout=30000;setRequestProperty("User-Agent","Islamic Prime Created by A Brothers Android");instanceFollowRedirects=true}
    private fun transfer(url:String,to:File,stop:()->Boolean,max:Long,report:(Long)->Unit={}){
        val c=conn(url);try{require(c.responseCode in 200..299){"Download HTTP ${c.responseCode}"};require(!c.contentType.orEmpty().contains("text/html")){"Audio source returned a web page"};c.inputStream.use{copy(it,to,stop,max,report)};require(c.contentLengthLong<=0||to.length()==c.contentLengthLong){"Incomplete download"};report(to.length())}finally{c.disconnect()}
    }
    private fun copy(input:InputStream,to:File,stop:()->Boolean,max:Long,report:(Long)->Unit={}){
        to.parentFile?.mkdirs();val b=ByteArray(65536);var n=0L;var mark=0L;to.outputStream().use{out->while(true){if(stop())throw InterruptedIOException("Canceled");val got=input.read(b);if(got<0)break;n+=got;require(n<=max){"File too large"};out.write(b,0,got);if(n-mark>=1048576){report(n);mark=n}}};require(n>0){"Empty download"}
    }
    private fun task(title:String,run:(()->Boolean,(Long,Int)->Unit)->Unit,done:()->Unit,total:Long=0,totalOf:(()->Long)?=null){
        if(downloading){Toast.makeText(this,"A download is already running",Toast.LENGTH_SHORT).show();return}
        downloading=true;val canceled=java.util.concurrent.atomic.AtomicBoolean();val v=LinearLayout(this).apply{orientation=0;setPadding(20,12,20,12)}
        val size=TextView(this);val pct=TextView(this);val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100};v.addView(size);v.addView(bar,LinearLayout.LayoutParams(0,-2,1f));v.addView(pct)
        val d=AlertDialog.Builder(this).setTitle(title).setView(v).setNegativeButton("Cancel"){_,_->canceled.set(true)}.setCancelable(false).show()
        io.execute{val result=runCatching{run({canceled.get()}){b,n->runOnUiThread{if(!isDestroyed){val all=totalOf?.invoke()?:total;size.text=(if(b==0L)"0 MB" else mb(b))+(if(all>0)" / ${mb(all)} (${mb((all-b).coerceAtLeast(0))} left) " else " ");bar.isIndeterminate=n<0;if(n>=0)bar.progress=n;pct.text=if(n<0)"" else " $n%"}}}};downloading=false
            result.exceptionOrNull()?.takeUnless{canceled.get()}?.let{Diagnostics.error(this,title,it)}
            runOnUiThread{if(!isDestroyed&&!isFinishing){d.dismiss();if(result.isSuccess)done() else if(!canceled.get())AlertDialog.Builder(this).setTitle("Download not completed").setMessage(result.exceptionOrNull()?.message?:"Check network and free space").setPositiveButton("OK",null).show()}}
        }
    }
    private fun downloadSets(q:JSONObject,picked:JSONObject?){val t=picked?.let{wanted->val id=wanted.getString("subfolder");if(saved(id))wanted else entries.firstOrNull{val x=it.getString("subfolder");isTranslation(x)&&saved(x)&&translationLanguage(x)==translationLanguage(id)}?:wanted};val list=listOfNotNull(q,t).filter{!saved(it.getString("subfolder"))};val total=list.sumOf{published(it.getString("subfolder"))}.takeIf{list.all{v->published(v.getString("subfolder"))>0}}?:0L;val progress=java.util.concurrent.ConcurrentHashMap<String,Long>()
        task("Downloading Quran audio",{stop,report->
            require(root.usableSpace>total+150000000L){"Not enough storage"}
            val exec=Executors.newFixedThreadPool(2);try{list.map{meta->exec.submit<Unit>{val id=meta.getString("subfolder");downloadSet(id,stop){b->progress[id]=b;val n=progress.values.sum();report(n,if(total>0)(n.toDouble()*100/total).toInt().coerceIn(0,99)else -1)}}}.forEach{it.get()}}finally{exec.shutdownNow()}
            p.edit().putString("qari",q.getString("subfolder")).putString("qariName",q.getString("name")).apply();if(t!=null)p.edit().putString("translator",t.getString("subfolder")).apply();report(progress.values.sum(),100)
        },{home()},total)
    }
    private fun downloadSet(id:String,stop:()->Boolean,report:(Long)->Unit){val target=archive(id);target.parentFile?.mkdirs();val temp=File(target.parentFile,"audio.part");val base=reciterUrl(id);val zip=sizes.optJSONObject(id)?.optJSONArray("zip")?.takeIf{it.optLong(1)>10000}?.optString(0)
        try{
            if(!zip.isNullOrBlank())try{transfer(base+zip,temp,stop,16000000000L,report);val keys=names(temp);if(idx.verses.all{keys.containsKey(it.file)}){check(temp.renameTo(target));return}}catch(e:Exception){if(stop())throw e;Diagnostics.error(this,"Archive download fallback",e)}finally{entryMaps.remove(temp.path)}
            var done=0L;java.util.zip.ZipOutputStream(temp.outputStream().buffered()).use{z->
                for(v in idx.verses){if(stop())throw InterruptedIOException("Canceled");val c=conn(base+v.file);try{require(c.responseCode==200){"Missing ${v.file} from EveryAyah"};val b=c.inputStream.use{input->val o=ByteArrayOutputStream();val buf=ByteArray(16384);while(true){if(stop())throw InterruptedIOException("Canceled");val n=input.read(buf);if(n<0)break;require(o.size()+n<50000000);o.write(buf,0,n)};o.toByteArray()};require(b.isNotEmpty());z.putNextEntry(java.util.zip.ZipEntry(v.file));z.write(b);z.closeEntry();done+=b.size;report(done)}finally{c.disconnect()}}
            };check(temp.renameTo(target))
        }finally{temp.delete()}
    }
    private val qaIndex by lazy{JSONObject(asset("qaida-index.json"))}
    private val qaRows by lazy{qaIndex.getJSONArray("tracks").let{a->(0 until a.length()).map{a.getJSONObject(it)}}}
    private fun qaArchive()=File(root,"noorani-qaida.zip")
    private fun confirmQaida(){if(qaArchive().isFile){qaida();return};val size=qaIndex.getLong("bytes");AlertDialog.Builder(this).setTitle("Download Noorani Qaida").setMessage("Download ${mb(size)} to private storage").setPositiveButton("Download"){_,_->task("Downloading Noorani Qaida",{stop,report->val temp=File(root,"noorani-qaida.part");try{transfer(QAIDA,temp,stop,size){report(it,(it*100/size).toInt().coerceAtMost(99))};require(temp.length()==size&&qaRows.all{names(temp).containsKey(it.getString("name").substringAfterLast('/'))});check(temp.renameTo(qaArchive()));report(size,100)}finally{entryMaps.remove(temp.path);temp.delete()}},{qaida()},size)}.setNegativeButton("Cancel",null).show()}
    private fun qaida(){if(!online&&!qaArchive().isFile){confirmQaida();return};release();mode="qaList";page();label("Noorani Qaida",25);val scope=if(online)"qaidaOnline" else "qaidaOffline";savedButtons(scope){qaida()};val tracks=qaRows.map{it.getString("title") to it.getString("name").substringAfterLast('/')};tracks.forEachIndexed{i,t->button(t.first+if(qaRows[i].getInt("bytes")==0)" (audio missing in ZIP)" else ""){if(qaRows[i].getInt("bytes")==0)Toast.makeText(this,"This part is empty in the supplied ZIP",Toast.LENGTH_LONG).show() else playExternal(scope,tracks,i){qaida()}}}}
    private fun onlineQa(key:String):android.media.MediaDataSource{val row=qaRows.first{it.getString("name").substringAfterLast('/')==key};val start=row.getLong("start");val length=row.getInt("compressed");val c=conn(QAIDA);val bytes=try{c.setRequestProperty("Range","bytes=$start-${start+length-1}");require(c.responseCode==206&&c.getHeaderField("Content-Range")=="bytes $start-${start+length-1}/${qaIndex.getLong("bytes")}"){ "Qaida source did not provide the requested audio" };val compressed=ByteArray(length);java.io.DataInputStream(c.inputStream).use{it.readFully(compressed)};java.util.zip.InflaterInputStream(compressed.inputStream(),java.util.zip.Inflater(true)).use{it.readBytes()}}finally{c.disconnect()};require(bytes.size==row.getInt("bytes")&&java.util.zip.CRC32().apply{update(bytes)}.value==row.getLong("crc"));return bytesSource(bytes)}
    private fun searchable(title:String,items:List<String>,lookup:((String)->Int)?=null,onCancel:(()->Unit)?=null,go:(Int)->Unit){val v=LinearLayout(this).apply{orientation=1};val list=ListView(this);list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_activated_1,items);list.choiceMode=ListView.CHOICE_MODE_SINGLE
        val b=Button(this).apply{text="Search"};v.addView(b);v.addView(list,LinearLayout.LayoutParams(-1,(350*resources.displayMetrics.density).toInt()));val d=AlertDialog.Builder(this).setTitle(title).setView(v).setNegativeButton("Cancel",null).setOnCancelListener{onCancel?.invoke()}.create();list.setOnItemClickListener{_,_,n,_->d.dismiss();go(n)}
        b.setOnClickListener{val field=EditText(this).apply{inputType=if(lookup==null)2 else 1;hint=if(lookup==null)"Number" else "Surah name or number"};AlertDialog.Builder(this).setTitle("Search $title").setView(field).setPositiveButton("Search"){_,_->val q=field.text.toString().trim();val n=lookup?.invoke(q)?:((q.toIntOrNull()?:0)-1);if(n in items.indices){list.setItemChecked(n,true);list.requestFocus();list.post{list.setSelectionFromTop(n,0);list.post{val child=list.getChildAt(n-list.firstVisiblePosition);child?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED)}}}else Toast.makeText(this,if(lookup==null)"Enter a number from 1 to ${items.size}" else "Not found. Enter a name or a number from 1 to ${items.size}",Toast.LENGTH_SHORT).show()}.setNegativeButton("Cancel",null).show()};d.show()}
    private fun browse(m:String){if(online){qari=p.getString("onlineQari","").orEmpty();if(qari.isBlank()){selectOnline(this,false){browse(m)};return};translator=if(enabled())p.getString("onlineTranslator","").orEmpty() else "";if(enabled()&&translator.isBlank()){selectOnline(this,true){browse(m)};return};browseList(m);return};val available=entries.filter{val q=it.getString("subfolder");!isTranslation(q)&&saved(q)};if(available.isEmpty()){chooseOffline(m);return}
        choose("Select downloaded Qari",available.map{it.getString("name")+" "+it.optString("bitrate")}){i->qari=available[i].getString("subfolder");p.edit().putString("qari",qari).putString("qariName",available[i].getString("name")).apply();translator=p.getString("translator","").orEmpty().takeIf{enabled()&&isTranslation(it)&&saved(it)}?:"";browseList(m)}
    }
    private fun browseList(m:String){
        fun label(v:QuranIndex.Verse)="${idx.suras[v.sura-1].name} Ayat ${v.aya}"
        if(m=="para")searchable("Para",idx.paras.map{"${it.name}\n${label(idx.verses[it.start])} to ${label(idx.verses[it.end])}"}){open(m,it)}
        else searchable("Surah",idx.suras.mapIndexed{i,a->"${i+1}  ${a.name}  ${a.end-a.start+1} Ayat"},lookup={q->surahFind(q)}){i->if(m=="ayat")ayatList(m,i) else open(m,i)}
    }
    private fun surahFind(q:String):Int{val n=q.toIntOrNull();if(n!=null)return n-1;var k=q.lowercase(Locale.ROOT).filter{it.isLetterOrDigit()};if(k.length>2&&k.endsWith("h"))k=k.dropLast(1);if(k.isEmpty())return -1
        return idx.suras.indexOfFirst{it.name.lowercase(Locale.ROOT).filter{c->c.isLetterOrDigit()}.contains(k)}}
    private fun ayatList(m:String,i:Int){val a=idx.suras[i];searchable("Ayat",(1..(a.end-a.start+1)).map{"Ayat $it"},onCancel={browseList(m)}){open(m,a.start+it)}}
    private fun current():QuranIndex.Part=when(mode){"para"->idx.paras[part];"surah"->idx.suras[part];"ruku"->QuranIndex.Part(rukuTitle,rukuStart,rukuEnd);else->{val v=idx.verses[part];QuranIndex.Part("${idx.suras[v.sura-1].name} Ayat ${v.aya}",part,part)}}
    private fun open(m:String,i:Int,v:Int=-1,offset:Int=0,translated:Boolean=false){translating=translated&&translator.isNotEmpty();mode=m;part=i;if(m=="ruku")pickRuku(i);val item=current();if(!online&&needDownload(item,translated){open(m,i,v,offset,translated)})return;verse=if(v in item.start..item.end)v else item.start;timeline=null;player(item.name);loadVerse(offset);if(!online)measure(item)}
    private fun measure(item:QuranIndex.Part){
        val gen=++timelineGeneration;val folder=dir(qari);val z=archive(qari);val tr=translator;val tz=archive(tr);val trFolder=dir(tr)
        durations.execute {
            val starts=LongArray(item.end-item.start+2);val splits=LongArray(starts.size-1)
            fun ms(file:File,zip:File,k:String):Long {val r=android.media.MediaMetadataRetriever();var src:android.media.MediaDataSource?=null
                return try{if(zip.isFile){src=source(zip,k);r.setDataSource(src)}else r.setDataSource(File(file,k).absolutePath);r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L}catch(_:Exception){0L}finally{runCatching{r.release()};src?.close()}}
            for(i in item.start..item.end){
                if(gen!=timelineGeneration || isDestroyed)return@execute
                val k=idx.verses[i].file;val first=ms(folder,z,k);val second=if(tr.isNotEmpty())ms(trFolder,tz,k)else 0L
                if(first<=0 || (tr.isNotEmpty() && second<=0))return@execute
                val p=i-item.start;splits[p]=first;starts[p+1]=starts[p]+first+second
            }
            runOnUiThread{if(gen==timelineGeneration&&!isDestroyed){leadTimes=splits;timeline=starts;update()}}
        }
    }
    private fun seekTo(p:Int){
        if(!prepared)return
        val list=timeline
        if(mode=="external" || list==null){media?.seekTo(p.toLong(),MediaPlayer.SEEK_CLOSEST);return}
        val item=current();val wanted=p.toLong().coerceIn(0L,list.last()-1)
        val index=list.binarySearch(wanted).let{if(it<0)-it-2 else it};val target=item.start+index
        val pos=wanted-list[index];val tr=translator.isNotEmpty()&&pos>=leadTimes[index];val offset=(pos-if(tr)leadTimes[index] else 0L).toInt()
        if(target==verse&&tr==translating)media?.seekTo(offset.toLong(),MediaPlayer.SEEK_CLOSEST)
        else {verse=target;translating=tr;loadVerse(offset,!paused)}
    }
    private fun formatTime(i:Int)=String.format(Locale.US,"%d:%02d",i/60000,i/1000%60)
    private fun player(name:String){val shown=titleView;if(shown!=null&&shown.isAttachedToWindow&&duration?.isAttachedToWindow==true){shown.text=name;return};page();val screen=content.parent as ScrollView;screen.isFillViewport=true;content.gravity=android.view.Gravity.BOTTOM;val density=resources.displayMetrics.density;fun dp(v:Int)=(v*density+.5f).toInt()
        val meta=QuietColumn(this).apply{orientation=1};content.addView(meta,LinearLayout.LayoutParams(-1,-2));meta.addView(TextView(this).apply{text=name;textSize=16f;maxLines=3;titleView=this});duration=TextView(this).also{it.text="0:00 / 0:00";meta.addView(it)}
        track=QuietSeek(this).apply{contentDescription="Seek";content.addView(this,LinearLayout.LayoutParams(-1,dp(48)));setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar?,p:Int,from:Boolean){loud=from;if(from&&!dragging)seekTo(p)};override fun onStartTrackingTouch(s:SeekBar?){dragging=true};override fun onStopTrackingTouch(s:SeekBar?){dragging=false;seekTo(s?.progress?:0)}})}
        fun newRow()=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL;layoutDirection=android.view.View.LAYOUT_DIRECTION_LTR;content.addView(this,LinearLayout.LayoutParams(-1,-2))}
        var row=newRow()
        fun small(icon:String,title:String,act:(Button)->Unit):Button=Button(this).apply{text=icon;contentDescription=title;isAllCaps=false;textSize=18f;minWidth=0;minimumWidth=0;minHeight=0;minimumHeight=0;includeFontPadding=false;setPadding(0,0,0,0);row.addView(this,LinearLayout.LayoutParams(0,dp(52),1f));setOnClickListener{act(this)}}
        small("|◀","Previous"){step(-1)};small("«","Rewind"){seek(-10000)}
        playBtn=small("Ⅱ","Pause"){if(prepared){val mp=media?:return@small;if(resetAfter&&mode=="external")step(0)else if(resetAfter){verse=current().start;translating=false;loadVerse()}else if(mp.isPlaying){mp.pause();paused=true}else{mp.start();paused=false};update()}}
        small("»","Fast Forward"){seek(10000)}
        row=newRow()
        small("▶|","Next"){step(1)};small("↻","Repeat ${if(repeat)"on" else "off"}"){repeat=!repeat;it.isSelected=repeat;it.contentDescription="Repeat ${if(repeat)"on" else "off"}"}
        small("⚑","Add to Bookmark"){saveItem(false)};small("★","Add to Favorite"){saveItem(true)}
    }
    private fun load(f:File,at:Int,auto:Boolean,key:String="",url:String?=null,assetPath:String?=null,qaOnline:Boolean=false){release();val generation=++playerEpoch;paused=!auto;resetAfter=false
        fun failed(e:Exception){if(generation!=playerEpoch)return;Diagnostics.error(this,"Playback ${f.name}",e);Toast.makeText(this,"Audio unavailable",Toast.LENGTH_LONG).show()}
        fun start(src:android.media.MediaDataSource?){if(generation!=playerEpoch||isDestroyed){src?.close();return};try{val mp=MediaPlayer();media=mp;when{src!=null->mp.setDataSource(src);assetPath!=null->BundledAudio.attach(this,mp,assetPath);url!=null->{val cached=if(url.startsWith("https://everyayah.com/"))onlineFile(url)else null;if(cached?.isFile==true)mp.setDataSource(cached.absolutePath)else mp.setDataSource(url)};key.isEmpty()->mp.setDataSource(f.absolutePath);else->mp.setDataSource(source(f,key))}
            mp.setOnPreparedListener{if(generation==playerEpoch){it.setOnSeekCompleteListener{if(generation==playerEpoch&&!prepared){prepared=true;if(auto)it.start()};update()};if(at>0)it.seekTo(at.coerceAtMost(it.duration).toLong(),MediaPlayer.SEEK_CLOSEST)else{prepared=true;if(auto)it.start();update()}}};mp.setOnCompletionListener{if(generation==playerEpoch)advance()};mp.setOnErrorListener{_,w,e->if(generation==playerEpoch){prepared=false;failed(IOException("MediaPlayer $w $e"))};true};mp.prepareAsync()}catch(e:Exception){failed(e)}}
        if(qaOnline||key.isNotEmpty()&&externalScope.startsWith("qaida")&&mode=="external")buffer.execute{runCatching{if(qaOnline)onlineQa(key)else source(f,key)}.fold({src->h.post{start(src)}},{e->h.post{failed(IOException(e))}})}else start(null)
    }
    private fun advance(){if(mode=="external"){if(repeat)step(0)else if((externalScope.startsWith("devotional:")&&isAuto())&& externalIndex<external.lastIndex)step(1)else{paused=true;resetAfter=true;update()};return}
        if(!translating && translator.isNotEmpty()){translating=true;loadVerse();return};translating=false
        val item=current();if(verse<item.end)verse++ else if(repeat)verse=item.start else if(isAuto()){val end=when(mode){"para"->idx.paras.lastIndex;"surah"->idx.suras.lastIndex;"ruku"->rukus[rukuPara].lastIndex;else->idx.verses.lastIndex};if(part<end){open(mode,part+1);return}else{paused=true;resetAfter=true;update();return}} else{paused=true;resetAfter=true;update();return};loadVerse()}
    private fun step(delta:Int){if(mode=="external"){var next=externalIndex+delta;if(externalScope.startsWith("qaida")&&delta!=0){while(next in qaRows.indices&&qaRows[next].getInt("bytes")==0)next+=delta};if(next in external.indices)playExternal(externalScope,external,next,back=externalReturn?:{home()});return};val limit=when(mode){"para"->idx.paras.lastIndex;"surah"->idx.suras.lastIndex;"ruku"->rukus[rukuPara].lastIndex;else->idx.verses.lastIndex};val target=(part+delta).coerceIn(0,limit);if(target!=part)open(mode,target)}
    private fun seek(ms:Int){if(prepared)media?.let{val list=timeline;val start=if(mode!="external"&&list!=null)list[verse-current().start]+(if(translating)leadTimes[verse-current().start]else 0L)else 0L;seekTo((start+it.currentPosition+ms).coerceIn(0L,list?.last()?:it.duration.toLong()).toInt())}}
    private fun update(){if(!prepared)return;val m=media?:return;try{val list=timeline;val start=if(mode!="external"&&list!=null)list[verse-current().start]+(if(translating)leadTimes[verse-current().start]else 0L)else 0L;val a=(start+m.currentPosition).toInt();val b=(list?.last()?:m.duration.toLong()).toInt();fun time(i:Int)=String.format(Locale.US,"%d:%02d",i/60000,i/1000%60)
        val shown=(if(mode !in listOf("qaida","external"))"Ayat ${idx.verses[verse].aya}${if(translating)" Translation" else ""}   " else "")+"${time(a)} / ${time(b)}";if(duration?.text?.toString()!=shown)duration?.text=shown;if(track?.max!=b)track?.max=b;if(!dragging&&kotlin.math.abs((track?.progress?:0)-a)>=1000)track?.progress=a;val sym=if(paused)"▶" else "Ⅱ";if(playBtn?.text?.toString()!=sym)playBtn?.text=sym;playBtn?.contentDescription=if(paused)"Play" else "Pause"}catch(_:IllegalStateException){}}
    private fun saveItem(fav:Boolean){if(!prepared&&!fav)return;val scope=if(mode=="external")externalScope else "";val key=savedKey(scope,fav);val a=JSONArray(p.getString(key,"[]"));val at=if(fav)0 else media?.currentPosition?:0
        val m=if(mode=="external"){val tracks=JSONArray();external.forEach{tracks.put(JSONArray().put(it.first).put(it.second))};JSONObject().put("tracks",tracks).put("i",externalIndex).put("title",external[externalIndex].first)}else JSONObject().put("mode",mode).put("online",online).put("part",part).put("verse",if(fav)current().start else verse).put("qari",qari).put("translated",!fav&&translating).put("translator",translator).put("title",current().name).put("rp",rukuPara)
        a.put(m.put("at",at));p.edit().putString(key,a.toString()).apply();Toast.makeText(this,if(fav)"Favorite saved" else "Bookmark saved",Toast.LENGTH_SHORT).show()
    }
    private fun release(){playerEpoch++;prepared=false;media?.release();media=null}
    override fun onStart(){super.onStart();h.removeCallbacks(tick);h.post(tick)}
    override fun onStop(){h.removeCallbacks(tick);super.onStop()}
    override fun onDestroy(){timelineGeneration++;durations.shutdownNow();buffer.shutdownNow();h.removeCallbacksAndMessages(null);release();super.onDestroy()}
    override fun onBackPressed(){if(playerShowing())backFromPlayer() else if(mode in listOf("tafsirList","qaList"))home() else super.onBackPressed()}
}
