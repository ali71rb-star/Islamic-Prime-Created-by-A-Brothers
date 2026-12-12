package com.abrothers.islamicprime
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.location.*
import android.media.ToneGenerator
import android.media.AudioManager
import android.os.*
import android.speech.tts.TextToSpeech
import android.view.WindowInsets
import android.widget.*
import kotlin.math.*
import org.json.JSONArray
open class HubPage:Activity(){
    protected lateinit var content:LinearLayout
    protected fun page(){val sc=ScrollView(this);content=LinearLayout(this).apply{orientation=1;setPadding(22,14,22,20)};sc.addView(content);setContentView(sc)
        if(Build.VERSION.SDK_INT>=35)sc.setOnApplyWindowInsetsListener{v,i->val b=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);i}}
    protected fun label(s:String,size:Int=17)=TextView(this).apply{text=s;textSize=size.toFloat();setPadding(0,10,0,10);content.addView(this)}
    protected fun button(s:String,action:()->Unit)=Button(this).apply{text=s;isAllCaps=false;content.addView(this);setOnClickListener{action()}}
}
class AzkarActivity:HubPage(){
    private val entries by lazy{val a=JSONArray(assets.open("asma.json").bufferedReader().use{it.readText()});(0 until a.length()).map{val r=a.getJSONArray(it);Triple(r.getString(0),r.getString(1),r.getInt(2))}}
    private val names by lazy{entries.map{it.first}}
    private var current=-1;private var count=0L;private var limit=100L;private var play=false
    private var tone:ToneGenerator?=null
    override fun onCreate(b:Bundle?){super.onCreate(b);home()}
    private fun picking(callback:(Int)->Unit){
        val labels=names.mapIndexed{i,x->"${i+1} $x"}
        val box=LinearLayout(this).apply{orientation=1};val list=ListView(this);list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_activated_1,labels);list.choiceMode=ListView.CHOICE_MODE_SINGLE
        val search=Button(this).apply{text="Search"};box.addView(search);box.addView(list,LinearLayout.LayoutParams(-1,(350*resources.displayMetrics.density).toInt()))
        val dialog=AlertDialog.Builder(this).setTitle("Select Zikr").setView(box).setNegativeButton("Cancel",null).create()
        list.setOnItemClickListener{_,_,i,_->dialog.dismiss();if(current!=i){current=i;limit=100;count=0};halt();callback(i)}
        search.setOnClickListener{
            val field=EditText(this).apply{inputType=1;hint="Number or name"}
            AlertDialog.Builder(this).setTitle("Search Zikr").setView(field).setPositiveButton("Search"){_,_->
                val q=field.text.toString().trim().lowercase(java.util.Locale.ROOT).removePrefix("ya ").trim()
                val n=q.toIntOrNull()?.minus(1)?:names.indexOfFirst{it.lowercase(java.util.Locale.ROOT).removePrefix("ya ").contains(q)}
                if(n in names.indices){list.setItemChecked(n,true);list.requestFocus();list.post{list.setSelectionFromTop(n,0);list.post{list.getChildAt(n-list.firstVisiblePosition)?.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED)}}}
                else Toast.makeText(this,"Not found. Enter a number from 1 to ${names.size} or a name",Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Cancel",null).show()
        }
        dialog.show()
    }
    private var screen=0
    private fun halt(){RangePlayer.stop();Playback.stop()}
    private fun playName(nameOnly:Boolean){Playback.stop();val entry=entries[current];val missing={Toast.makeText(this,"Audio for this name is not available",Toast.LENGTH_SHORT).show();Unit};if(entry.second.isEmpty()){RangePlayer.stop();missing();return};RangePlayer.play(this,entry.second,0,if(nameOnly)entry.third else Int.MAX_VALUE,missing)}
    override fun onBackPressed(){when(screen){2->{halt();asma()};1->{halt();home()};else->super.onBackPressed()}}
    private fun home(){screen=0;page();label("Azkar",24);button("Asma-ul-Husna"){asma()}}
    private fun asma(focus:Boolean=false){screen=1;page();label("Asma-ul-Husna",24);val nameButton=button(if(current<0)"Select Zikr" else names[current]){picking{asma(true);playName(false)}};if(focus)nameButton.post{nameButton.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null)};if(current>=0){button("Play"){playName(false)};button("Counter"){counter()}}}
    private fun counter(){screen=2;page();val quiet=QuietColumn(this).apply{orientation=1};content.addView(quiet);val heading=TextView(this).apply{textSize=26f;setPadding(0,10,0,10);quiet.addView(this)};button("Select"){picking{counter()}};lateinit var up:Button;lateinit var reset:Button
        fun show(){heading.text="${names[current]}\n$count";up.contentDescription="Increase, $count";up.isEnabled=limit==0L||count<limit;reset.visibility=if(up.isEnabled)android.view.View.GONE else android.view.View.VISIBLE}
        button("Limit Set To ${if(limit==0L)"Unlimited" else limit}"){
            val values=listOf(100L,200L,500L,1000L);AlertDialog.Builder(this).setTitle("Limit Set To").setItems(arrayOf("100","200","500","1000","Custom","Unlimited")){_,i->
                if(i==4){val number=EditText(this).apply{inputType=2};AlertDialog.Builder(this).setTitle("Custom limit").setView(number).setPositiveButton("OK"){_,_->number.text.toString().toLongOrNull()?.takeIf{it>0}?.let{limit=it;count=min(count,it);counter()}}.setNegativeButton("Cancel",null).show()}
                else{limit=if(i==5)0 else values[i];if(limit>0)count=min(count,limit);counter()}
            }.show()
        }
        content.addView(CheckBox(this).apply{text="Play ${names[current]} While Counting";isChecked=play;setOnCheckedChangeListener{_,b->play=b}})
        button("Decrease"){if(count>0){count--;click();show()}}
        up=button("Increase"){if(count<Long.MAX_VALUE && (limit==0L || count<limit)){count++;click();show()}}
        reset=button("Reset to Start Again"){count=0;show()};show()
    }
    private fun click(){try{if(play)playName(true) else{if(tone==null)tone=ToneGenerator(AudioManager.STREAM_MUSIC,40);tone?.startTone(ToneGenerator.TONE_PROP_BEEP,45)}}catch(e:Exception){Diagnostics.error(this,"Tasbih playback",e)}}
    override fun onStop(){halt();tone?.release();tone=null;super.onStop()}
}
internal object CompassMath {
    fun bearing(lat:Double,lng:Double):Double {val p=Math.toRadians(lat);val k=Math.toRadians(21.422487);val d=Math.toRadians(39.826206-lng);return norm(Math.toDegrees(atan2(sin(d)*cos(k),cos(p)*sin(k)-sin(p)*cos(k)*cos(d))))}
    fun norm(n:Double)=(n%360+360)%360
    fun delta(from:Double,to:Double)=norm(to-from+180)-180
    fun cardinal(n:Double)=listOf("North","North East","East","South East","South","South West","West","North West")[((norm(n)+22.5)/45).toInt()%8]
}
class QiblaActivity:HubPage(),SensorEventListener{
    private lateinit var text:TextView;private lateinit var distanceView:TextView;private lateinit var placeView:TextView;private val h=Handler(Looper.getMainLooper())
    private val sm by lazy{getSystemService(SensorManager::class.java)};private val lm by lazy{getSystemService(LocationManager::class.java)}
    private var tts:TextToSpeech?=null;private var ready=false;private var position:Location?=null;private var heading:Double?=null
    private var place:String?=null;private var locked=false;private var lastSpeech=0L;private var spoken="";private var listener:LocationListener?=null
    private var gravity:FloatArray?=null;private var magnetic:FloatArray?=null
    private var speechUnavailable=false;private var gotEvents=false;private var paused=false
    private var speechEpoch=0;private var lastUi=0L;private var lastGuide=""
    override fun onCreate(b:Bundle?){super.onCreate(b);page();label("Qibla",24)
        val quiet=QuietColumn(this).apply{orientation=1};content.addView(quiet)
        fun info(s:String)=TextView(this).apply{text=s;textSize=17f;setPadding(0,10,0,10);quiet.addView(this)}
        distanceView=info("").apply{visibility=android.view.View.GONE};placeView=info("").apply{visibility=android.view.View.GONE}
        val auto=QiblaSettings.auto(this)
        text=info(if(auto)"Hold the phone flat. Qibla guidance starts automatically." else "Hold the phone flat and press Start")
        if(!auto)button("Start"){start()}
        val engine=QiblaSettings.prefs(this).getString("engine",null);initSpeech(engine,engine==null)
        if(auto)start()
    }
    private fun initSpeech(engine:String?,retry:Boolean){
        val epoch=++speechEpoch;tts?.shutdown();ready=false;speechUnavailable=false
        tts=TextToSpeech(this,{status->h.post{
            if(isDestroyed || speechEpoch!=epoch)return@post
            val t=tts?:return@post
            val native=t.voice?.locale
            ready=status==TextToSpeech.SUCCESS && (listOf(java.util.Locale.US,java.util.Locale.UK,java.util.Locale.getDefault(),native).filterNotNull().distinct().any{t.setLanguage(it)>=0} || t.voice!=null)
            if(ready)t.setSpeechRate(QiblaSettings.speed(this).toFloatOrNull()?:1f)
            if(!ready){
                val alternative=if(retry)t.engines.firstOrNull{it.name!=t.defaultEngine}?.name else null
                if(alternative!=null){t.shutdown();initSpeech(alternative,false)}else{speechUnavailable=true;Diagnostics.error(this,"Qibla TTS no installed speech voice")}
            }
        }},engine)
    }
    private fun showWhere(l:Location){val r=FloatArray(1);Location.distanceBetween(l.latitude,l.longitude,21.422487,39.826206,r)
        val d=String.format(java.util.Locale.US,"%,d",(r[0]/1000).roundToInt())+" km from Makkah Mukarramah";val w="Location: "+(place?:String.format(java.util.Locale.US,"%.4f, %.4f",l.latitude,l.longitude))
        if(distanceView.text.toString()!=d){distanceView.text=d;distanceView.visibility=android.view.View.VISIBLE};if(placeView.text.toString()!=w){placeView.text=w;placeView.visibility=android.view.View.VISIBLE}}
    private fun lookup(x:Location){Thread{val s=try{QiblaSettings.placeOf(android.location.Geocoder(this).getFromLocation(x.latitude,x.longitude,1).orEmpty())}catch(e:Exception){null};if(s!=null){QiblaSettings.savePlace(this,s);h.post{place=s;position?.let{showWhere(it)}}}}.start()}
    private fun listen(sensor:Sensor?,accel:Sensor?,mag:Sensor?){
        sm.unregisterListener(this);gravity=null;magnetic=null;gotEvents=false
        if(sensor!=null){sm.registerListener(this,sensor,SensorManager.SENSOR_DELAY_UI);if(accel!=null&&mag!=null)h.postDelayed({if(!gotEvents&&!isDestroyed){sm.unregisterListener(this);sm.registerListener(this,accel,SensorManager.SENSOR_DELAY_UI);sm.registerListener(this,mag,SensorManager.SENSOR_DELAY_UI)}},2500)}
        else if(accel!=null&&mag!=null){sm.registerListener(this,accel,SensorManager.SENSOR_DELAY_UI);sm.registerListener(this,mag,SensorManager.SENSOR_DELAY_UI)}
    }
    private fun start(){
        if(speechUnavailable)AlertDialog.Builder(this).setTitle("Speech voice unavailable").setMessage("Install or enable a text to speech voice. The visual compass can still work.").setPositiveButton("Speech settings"){_,_->try{startActivity(Intent("com.android.settings.TTS_SETTINGS"))}catch(e:Exception){Diagnostics.error(this,"Open speech settings",e);try{startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))}catch(x:Exception){Diagnostics.error(this,"Install speech data",x)}}}.setNegativeButton("Close",null).show()
        val sensor=sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?:sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val accel=sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);val mag=sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val noCompass=sensor==null&&(accel==null||mag==null)
        fun reportBearing(x:Location){val b=CompassMath.bearing(x.latitude,x.longitude);val msg="Qibla is ${CompassMath.cardinal(b)}, ${b.roundToInt()} degrees from true north. Compass sensor unavailable.";showWhere(x);text.text=msg;if(ready)tts?.speak(msg,TextToSpeech.QUEUE_FLUSH,null,"qibla-bearing")}
        listener?.let{lm.removeUpdates(it)};listener=null;heading=null;locked=false;spoken="";lastGuide=""
        val saved=QiblaSettings.gps(this)
        if(saved!=null){
            val fixed=Location("gps").apply{latitude=saved.first;longitude=saved.second};position=fixed;place=saved.third;showWhere(fixed)
            if(saved.third==null)lookup(fixed)
            if(noCompass)reportBearing(fixed) else listen(sensor,accel,mag)
            return
        }
        if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION),44);return}
        try{val providers=lm.getProviders(true).filter{it!=LocationManager.PASSIVE_PROVIDER};val provider=providers.firstOrNull{it==LocationManager.GPS_PROVIDER && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==0}?:providers.firstOrNull()
            if(provider==null){text.text="Turn on location services once to detect your position";Diagnostics.error(this,"Qibla location provider unavailable");return}
            text.text="Finding GPS location";listen(sensor,accel,mag)
            val l=object:LocationListener{override fun onLocationChanged(x:Location){position=x;QiblaSettings.saveGps(this@QiblaActivity,x.latitude,x.longitude,null);lookup(x);lm.removeUpdates(this);listener=null;if(noCompass)reportBearing(x)};override fun onProviderEnabled(p:String){};override fun onProviderDisabled(p:String){};override fun onStatusChanged(p:String?,s:Int,b:Bundle?){} }
            listener=l;lm.requestSingleUpdate(provider,l,Looper.getMainLooper());h.postDelayed({if(listener===l){lm.removeUpdates(l);listener=null;if(position==null){text.text="Location not available Try again outdoors";Diagnostics.error(this,"Qibla location timeout")}}},20000)
        }catch(e:Exception){text.text="Location unavailable";Diagnostics.error(this,"Qibla location",e)}
    }
    override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==44 && g.any{it==0})start() else Diagnostics.error(this,"Qibla location permission denied")}
    override fun onSensorChanged(e:SensorEvent){val l=position?:return;gotEvents=true;val a=FloatArray(9);val v=FloatArray(3);when(e.sensor.type){
        Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_MAGNETIC_FIELD->{if(e.sensor.type==Sensor.TYPE_ACCELEROMETER)gravity=e.values.copyOf() else magnetic=e.values.copyOf();if(!SensorManager.getRotationMatrix(a,null,gravity?:return,magnetic?:return))return}
        else->SensorManager.getRotationMatrixFromVector(a,e.values)
        };SensorManager.getOrientation(a,v)
        if(abs(v[1])>1.0f){val r=FloatArray(9);SensorManager.remapCoordinateSystem(a,SensorManager.AXIS_X,SensorManager.AXIS_Z,r);SensorManager.getOrientation(r,v)}
        val dec=GeomagneticField(l.latitude.toFloat(),l.longitude.toFloat(),l.altitude.toFloat(),System.currentTimeMillis()).declination
        val raw=CompassMath.norm(Math.toDegrees(v[0].toDouble())+dec)
        val hd=heading?.let{CompassMath.norm(it+0.15*CompassMath.delta(it,raw))}?:raw;heading=hd
        val target=CompassMath.bearing(l.latitude,l.longitude);val diff=CompassMath.delta(hd,target)
        if(locked && abs(diff)>9)locked=false else if(!locked && abs(diff)<=4)locked=true
        val dir=CompassMath.cardinal(hd);val qdir=CompassMath.cardinal(target);val side=if(diff>0)"right" else "left";val deg=abs(diff).roundToInt()
        val lv=QiblaSettings.level(this)
        val guide=when{locked->"You are facing Qibla";lv==0->"Not facing Qibla yet";lv==1->"Facing $dir. Qibla is $qdir. Turn $side.";else->"Facing $dir. Qibla is $qdir. Turn $side $deg degrees."}
        val cue=if(lv==0&&!locked)"" else guide
        val now=SystemClock.elapsedRealtime()
        if(guide!=lastGuide||now-lastUi>600){lastGuide=guide;lastUi=now;showWhere(l);val body=guide+"\nFacing $dir ${hd.roundToInt()}°\nQibla $qdir ${target.roundToInt()}°";if(text.text.toString()!=body)text.text=body}
        if(cue.isEmpty())spoken="" else if(ready && cue!=spoken && (locked||now-lastSpeech>2400)){spoken=cue;lastSpeech=now;if(tts?.speak(cue,TextToSpeech.QUEUE_FLUSH,null,"qibla")==TextToSpeech.ERROR)Diagnostics.error(this,"Qibla TTS speak failed")}
    }
    override fun onAccuracyChanged(s:Sensor?,accuracy:Int){}
    override fun onResume(){super.onResume();if(paused){paused=false;if(QiblaSettings.auto(this)||position!=null)start()}}
    override fun onPause(){paused=true;sm.unregisterListener(this);listener?.let{lm.removeUpdates(it)};listener=null;h.removeCallbacksAndMessages(null);tts?.stop();super.onPause()}
    override fun onDestroy(){h.removeCallbacksAndMessages(null);tts?.shutdown();super.onDestroy()}
}
