package com.abrothers.islamicprime
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.location.Address
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
internal object QiblaSettings {
    val levels=listOf("Low","Medium","High")
    private val speeds=listOf("1.0","1.5","1.75","2.0","2.5","3.0")
    fun prefs(c:Context)=c.getSharedPreferences("qibla",0)
    fun level(c:Context)=prefs(c).getInt("level",1).coerceIn(0,2)
    fun auto(c:Context)=prefs(c).getBoolean("auto",false)
    fun speed(c:Context)=prefs(c).getString("speed","1.0")?:"1.0"
    fun gps(c:Context):Triple<Double,Double,String?>?{val v=prefs(c).getString("gps",null)?.split(',')?:return null;val a=v.getOrNull(0)?.toDoubleOrNull()?:return null;val b=v.getOrNull(1)?.toDoubleOrNull()?:return null;return Triple(a,b,prefs(c).getString("gpsPlace",null))}
    fun saveGps(c:Context,lat:Double,lng:Double,place:String?){prefs(c).edit().putString("gps","$lat,$lng").putString("gpsPlace",place).apply()}
    fun savePlace(c:Context,place:String){prefs(c).edit().putString("gpsPlace",place).apply()}
    fun placeOf(a:List<Address>):String?=a.firstOrNull()?.let{x->listOf(x.locality?:x.subAdminArea?:x.adminArea,x.countryName).filterNotNull().joinToString(", ").ifBlank{null}}
    private fun engines(c:Context):List<TextToSpeech.EngineInfo>{val t=TextToSpeech(c){};val list=t.engines;t.shutdown();return list}
    private fun pick(a:Activity,title:String,options:List<String>,current:Int,save:(Int)->Unit){var i=current;AlertDialog.Builder(a).setTitle(title).setSingleChoiceItems(options.toTypedArray(),i){_,n->i=n}.setPositiveButton("Save"){_,_->save(i)}.setNegativeButton("Cancel",null).show()}
    fun show(a:Activity){
        val p=prefs(a);val engineList=engines(a)
        val box=LinearLayout(a).apply{orientation=1;setPadding(18,8,18,8)}
        val autoBox=CheckBox(a).apply{text="Start Qibla guidance automatically";isChecked=auto(a);setOnCheckedChangeListener{_,on->p.edit().putBoolean("auto",on).apply()}}
        val levelBox=Button(a);val ttsBox=Button(a);val speedBox=Button(a)
        fun refresh(){levelBox.text="Select Level: "+levels[level(a)];ttsBox.text="Select TTS: "+(engineList.firstOrNull{it.name==p.getString("engine",null)}?.label?:"System default");speedBox.text="Select Speed: "+speed(a)+"x"}
        box.addView(autoBox);listOf(levelBox,ttsBox,speedBox).forEach{it.isAllCaps=false;box.addView(it)}
        levelBox.setOnClickListener{pick(a,"Select Level",levels,level(a)){i->p.edit().putInt("level",i).apply();refresh()}}
        ttsBox.setOnClickListener{pick(a,"Select TTS",listOf("System default")+engineList.map{it.label},(engineList.indexOfFirst{it.name==p.getString("engine",null)}+1).coerceAtLeast(0)){i->p.edit().putString("engine",engineList.getOrNull(i-1)?.name).apply();refresh()}}
        speedBox.setOnClickListener{pick(a,"Select Speed",speeds.map{it+"x"},speeds.indexOf(speed(a)).coerceAtLeast(0)){i->p.edit().putString("speed",speeds[i]).apply();refresh()}}
        refresh();AlertDialog.Builder(a).setTitle("Qibla Settings").setView(box).setPositiveButton("Close",null).show()
    }
}
