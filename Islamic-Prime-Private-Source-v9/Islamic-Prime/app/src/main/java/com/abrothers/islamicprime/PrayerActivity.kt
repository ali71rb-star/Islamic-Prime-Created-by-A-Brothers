@file:Suppress("DEPRECATION")
package com.abrothers.islamicprime
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.*
import android.net.Uri
import android.os.*
import android.provider.*
import android.text.*
import android.view.*
import android.widget.*
import org.json.*
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.*
class PrayerActivity:Activity(){
    private val handler=Handler(Looper.getMainLooper())
    private val p by lazy { PrayerData.prefs(this) }
    private lateinit var panel:LinearLayout
    private lateinit var title:TextView
    private lateinit var dates:TextView
    private lateinit var message:TextView
    private val times=mutableListOf<Button>()
    private lateinit var upcoming:TextView
    private var customFor=-1
    private var busy=false
    private var updating=false
    private fun say(s:String){val am=getSystemService(android.view.accessibility.AccessibilityManager::class.java);if(am!=null&&am.isEnabled)window.decorView.announceForAccessibility(s) else toast(s)}
    private var note=""
    private var loading=false
    private val tick=object:Runnable{override fun run(){render();handler.postDelayed(this,1000)}}
    override fun onCreate(state:Bundle?) {
        super.onCreate(state);customFor=state?.getInt("custom",-1)?:-1
        val container=ScrollView(this);panel=QuietColumn(this).apply{orientation=1;setPadding(16,16,16,20)};container.addView(panel)
        if(Build.VERSION.SDK_INT>=35){container.setOnApplyWindowInsetsListener { v,i->val b=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);i }}
        setContentView(container)
        title=label("Prayer Times",24);dates=label("",16)
        upcoming=label("Upcoming Prayer",20)
        btn("Settings") { options() }
        message=label("",14)
        for(i in 0..4){val btn=Button(this).apply{text=PrayerData.names[i];isAllCaps=false;setOnClickListener{prayerOptions(i)}};panel.addView(btn);times+=btn}
        btn("Refresh Prayer Times") { refresh(true) }
        btn("Open Table") { open(Intent(Intent.ACTION_VIEW,Uri.parse(PrayerData.city(this)?.let(PrayerData::source)?:PrayerData.site))) }
        render();if(PrayerData.city(this)!=null)refresh(false)
    }
    override fun onSaveInstanceState(out:Bundle){out.putInt("custom",customFor);super.onSaveInstanceState(out)}
    override fun onResume(){super.onResume();Recovery.ensure(this);PrayerAlarms.refresh(this);handler.removeCallbacks(tick);tick.run()}
    override fun onPause(){handler.removeCallbacks(tick);super.onPause()}
    override fun dispatchKeyEvent(e:KeyEvent):Boolean {
        if(AzanService.volumeStop && (e.keyCode==KeyEvent.KEYCODE_VOLUME_UP||e.keyCode==KeyEvent.KEYCODE_VOLUME_DOWN)){
            if(e.action==KeyEvent.ACTION_DOWN)AzanService.stop(this)
            return true
        };return super.dispatchKeyEvent(e)
    }
    private fun label(s:String,size:Int)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(Color.rgb(20,40,55));setPadding(0,8,0,8);panel.addView(this)}
    private fun btn(s:String,action:()->Unit){panel.addView(Button(this).apply{text=s;isAllCaps=false;setOnClickListener{action()}})}
    private fun open(i:Intent){try{startActivity(i)}catch(e:Exception){toast("This system option is not available");Diagnostics.error(this,"Opening Android settings",e)}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun TextView.put(s:String){if(text.toString()!=s)text=s}
    private fun render(){
        val c=PrayerData.city(this)
        title.text=c?.let(PrayerData::name)?:"Prayer Times"
        if(c==null){dates.text="Select a city or use your location.";message.text=note;times.forEachIndexed{i,v->v.put(PrayerData.names[i])};upcoming.text="Upcoming Prayer\nTimetable unavailable";return}
        val d=PrayerData.today(c);val now=ZonedDateTime.now(PrayerData.zone(c,d));val row=PrayerData.rows(this).optJSONArray(d.toString())
        dates.text=now.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy  h:mm:ss a",Locale.US))+"\n"+(PrayerData.hijri(this,d)?:"Hijri date unavailable")
        val warn=if(!ExactDelivery.canExact(this)) "\nAlarms & reminders access is needed for Azan." else ""
        message.text=(if(loading)"Updating from Dawat-e-Islami" else if(note.isNotBlank()) note else if(row==null)"Today’s verified timetable is not available yet." else "Dawat-e-Islami  ${if(p.getBoolean("shafi",false))"Shafi" else "Hanafi"}")+warn
        val timeFormat=DateTimeFormatter.ofPattern("h:mm:ss a",Locale.US)
        val shafi=p.getBoolean("shafi",false)
        for(i in times.indices) times[i].put(PrayerData.names[i]+if(row==null)"" else " "+java.time.LocalTime.ofSecondOfDay(PrayerData.second(row,i,shafi).toLong()).format(timeFormat))
        val next=PrayerData.nextPrayer(this,c,now.toInstant())
        upcoming.text=if(next==null)"Upcoming Prayer\nTimetable unavailable" else {
            val left=java.time.Duration.between(now.toInstant(),next.second.toInstant()).seconds.coerceAtLeast(0)
            "Upcoming Prayer\n${PrayerData.names[next.first]} ${next.second.format(timeFormat)}\n${left/3600} h ${left/60%60} m ${left%60} s remaining"
        }
        if(row==null && !loading && note.isBlank()) refresh(false)
    }
    private var pendingRefresh=false
    private fun refresh(force:Boolean){if(PrayerData.city(this)==null)return;if(loading){pendingRefresh=true;return};loading=true;note="";val started=PrayerData.city(this)?.toString()
        PrayerData.pool.execute {
            val result=runCatching { PrayerData.refresh(this,force) }
            result.exceptionOrNull()?.let { Diagnostics.error(this,"Prayer timetable refresh",it) }
            runOnUiThread { if(!isDestroyed){ loading=false;if(pendingRefresh||PrayerData.city(this)?.toString()!=started){pendingRefresh=false;refresh(true);return@runOnUiThread};note=if(result.isFailure)"Could not update. Last verified times are used only for their dated rows." else if(PrayerData.city(this)?.let { c-> !PrayerData.rows(this).has(PrayerData.today(c).toString()) } == true) "No verified timetable for today." else "";render() } }
        }
    }
    private fun <T> fetch(work:()->T,callback:(T)->Unit){busy=true
        PrayerData.pool.execute {val r=runCatching(work);runOnUiThread { busy=false;if(!isFinishing&&!isDestroyed)r.fold(callback){ updating=false;Diagnostics.error(this,"Prayer location lookup",it);toast("Location lookup failed. Try Search Location again.") }}}
    }
    private fun searchCountries(){
        var country:JSONObject?=p.getString("manualCountry",null)?.let{runCatching{JSONObject(it)}.getOrNull()};var cached:List<JSONObject>?=null
        val box=LinearLayout(this).apply{orientation=1;setPadding(18,8,18,8)}
        val countryBox=Button(this).apply{text=country?.let{"Select Country: "+it.optString("country_name")}?:"Select Country";isAllCaps=false}
        val cityBox=Button(this).apply{text="Select Your City";isAllCaps=false;isEnabled=country!=null}
        box.addView(countryBox);box.addView(cityBox)
        val dialog=AlertDialog.Builder(this).setTitle("Manual Search").setView(box).setNegativeButton("Cancel",null).create()
        fun pick(list:List<JSONObject>){choose("Select Your City",list,"city","cities"){dialog.dismiss();selected(it)}}
        countryBox.setOnClickListener{if(busy)return@setOnClickListener;fetch({PrayerData.countries()}){list->choose("Select Country",list,"country_name","countries"){c->country=c;cached=null;p.edit().putString("manualCountry",c.toString()).apply();countryBox.text="Select Country: "+c.optString("country_name");cityBox.text="Select Your City";cityBox.isEnabled=true;cityBox.post{cityBox.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null)}}}}
        cityBox.setOnClickListener{val c=country?:return@setOnClickListener;val ready=cached;if(ready!=null)pick(ready) else if(!busy)fetch({PrayerData.cities(c.getString("locale"))}){list->cached=list;pick(list)}}
        dialog.show()
    }
    private fun choose(caption:String,items:List<JSONObject>,key:String,noun:String,chosen:(JSONObject)->Unit){
        val ll=LinearLayout(this).apply{orientation=1};val row=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL}
        val search=EditText(this).apply{hint="Search";setSingleLine(true);imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH}
        val count=TextView(this).apply{setPadding(14,0,4,0)}
        row.addView(search,LinearLayout.LayoutParams(0,-2,1f));row.addView(count);ll.addView(row)
        val list=ListView(this);ll.addView(list,LinearLayout.LayoutParams(-1,(350*resources.displayMetrics.density).toInt()))
        val dialog=AlertDialog.Builder(this).setTitle(caption).setView(ll).setNegativeButton("Cancel",null).create()
        var filtered=items
        val adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,mutableListOf<String>());adapter.setNotifyOnChange(false);list.adapter=adapter
        val refreshList=Runnable{adapter.clear();adapter.addAll(filtered.map{it.optString(key)});adapter.notifyDataSetChanged();count.text="${filtered.size} $noun"}
        refreshList.run()
        val am=getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){};override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){
            if(c==1&&b==0&&s!=null&&a<s.length&&am!=null&&am.isEnabled)search.announceForAccessibility(s[a].toString())
            filtered=PrayerData.search(items,key,s.toString());handler.removeCallbacks(refreshList);handler.postDelayed(refreshList,250)};override fun afterTextChanged(s:Editable?){}})
        dialog.setOnDismissListener{handler.removeCallbacks(refreshList)}
        list.setOnItemClickListener{_,_,i,_->dialog.dismiss();chosen(filtered[i])};dialog.show()
    }
    private fun selected(item:JSONObject){PrayerData.select(this,item);PrayerAlarms.refresh(this);refresh(true);render()}
    private fun customSilent()=PrayerData.prefs(this).getString("silentDurations","").orEmpty().split(',').mapNotNull{it.toIntOrNull()}.filter{it in 1..1439}
    private fun saveSilent(list:List<Int>){PrayerData.prefs(this).edit().putString("silentDurations",list.joinToString(",")).apply()}
    private fun locate(){
        if(updating||busy){say("Please wait, location is updating");return}
        if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){ requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION),22);return }
        val lm=getSystemService(LocationManager::class.java)
        if(!lm.isLocationEnabled){say("Location is off. Turn on location, then try again.");try{startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))}catch(e:Exception){Diagnostics.error(this,"Open location settings",e)};return}
        updating=true;say("Updating location, please wait")
        try {
            val providers=lm.getProviders(true).filter{it!=LocationManager.PASSIVE_PROVIDER}
            val cached=providers.mapNotNull { runCatching{lm.getLastKnownLocation(it)}.getOrNull() }.maxByOrNull{it.time}
            if(cached!=null && System.currentTimeMillis()-cached.time<30000 && cached.accuracy<=40){resolve(cached);return}
            val usable=providers.filter{it!=LocationManager.GPS_PROVIDER||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==0}
            if(usable.isEmpty()){updating=false;toast("Turn on location or use Search Location");return}
            var active=true;var best=cached?.takeIf{System.currentTimeMillis()-it.time<90000}
            val wantGps=LocationManager.GPS_PROVIDER in usable
            val listener=object:LocationListener {
                override fun onLocationChanged(l:Location){if(active){if(best==null || l.accuracy<best!!.accuracy)best=l;if(!wantGps || l.accuracy<=60f){active=false;lm.removeUpdates(this);if(!isDestroyed)resolve(best?:l) else updating=false}}}
                override fun onProviderEnabled(p:String){};override fun onProviderDisabled(p:String){};override fun onStatusChanged(p:String?,s:Int,b:Bundle?){}
            }
            var registered=0;for(provider in usable)try{lm.requestSingleUpdate(provider,listener,Looper.getMainLooper());registered++}catch(e:Exception){Diagnostics.error(this,"Location provider $provider",e)}
            if(registered==0){if(cached!=null)resolve(cached)else{updating=false;toast("Location unavailable")};return}
            handler.postDelayed({if(active){active=false;lm.removeUpdates(listener);if(!isDestroyed){if(best!=null)resolve(best!!)else{updating=false;Diagnostics.error(this,"All location providers timed out");toast("Location unavailable Use Manual Search")}}else updating=false}},22000)
        }catch(e:Exception){updating=false;Diagnostics.error(this,"Android location",e);toast("Location unavailable. Use Search Location.")}
    }
    private fun resolve(l:Location){fetch({
        val address=try { Geocoder(this).getFromLocation(l.latitude,l.longitude,3).orEmpty() } catch(e:Exception){Diagnostics.error(this,"Reverse geocoding",e);emptyList()}
        val tm=getSystemService(android.telephony.TelephonyManager::class.java)
        val codes=(address.mapNotNull{it.countryCode}+listOf(tm?.networkCountryIso,tm?.simCountryIso,runCatching{android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id)}.getOrNull(),Locale.getDefault().country)).mapNotNull{it?.uppercase(Locale.US)?.takeIf{c->c.length==2&&c[0].isLetter()}}.distinct()
        val names=address.flatMap{listOf(it.locality,it.subLocality,it.subAdminArea,it.adminArea)}.filterNotNull()
        QiblaSettings.saveGps(this,l.latitude,l.longitude,QiblaSettings.placeOf(address))
        PrayerData.resolve(codes,l.latitude,l.longitude,names)
    }){r->
        updating=false
        if(r==null){Diagnostics.error(this,"GPS city not found in Dawat-e-Islami catalog");toast("Not Found")}
        else r.second?.let{selected(it);say("Location updated: "+PrayerData.name(it))}?:run{Diagnostics.error(this,"GPS city not matched in Dawat-e-Islami catalog");say("Choose your city");fetch({PrayerData.cities(r.first)}){cities->choose("Select Your City",cities,"city","cities"){selected(it)}}}
    }}
    override fun onRequestPermissionsResult(request:Int,permissions:Array<out String>,res:IntArray){super.onRequestPermissionsResult(request,permissions,res);if(res.any{it!=0})Diagnostics.error(this,"Prayer permission denied $request");if(request==22 && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==0) locate();if(request==23&&res.firstOrNull()==0&&Build.VERSION.SDK_INT>=31&&!ExactDelivery.canExact(this))open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))}
    private fun options(){
        val layout=LinearLayout(this).apply{orientation=1;setPadding(18,0,18,8)}
        fun add(s:String,f:()->Unit){layout.addView(Button(this).apply{text=s;isAllCaps=false;setOnClickListener{f()}})}
        val spin=Spinner(this).apply{adapter=ArrayAdapter(this@PrayerActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Hanafi","Shafi"));setSelection(if(p.getBoolean("shafi",false))1 else 0)};layout.addView(spin)
        val vol=CheckBox(this).apply{text="Stop Azan on Volume Press";isChecked=p.getBoolean("globalVolume",(0..4).any{p.getBoolean("volume$it",false)})};layout.addView(vol)
        val dialog=AlertDialog.Builder(this).setTitle("Prayer Times Settings").setView(ScrollView(this).apply{addView(layout)}).setPositiveButton("Save"){_,_->p.edit().putBoolean("shafi",spin.selectedItemPosition==1).putBoolean("globalVolume",vol.isChecked).apply();PrayerAlarms.refresh(this);render()}.setNegativeButton("Cancel",null).create()
        add("Use My Current Location"){dialog.dismiss();locate()};add("Manual Search"){dialog.dismiss();searchCountries()};add("Custom Azan"){dialog.dismiss();customLibrary()};dialog.show()
    }
    private fun library():List<Pair<String,String>> {
        val o=JSONObject(p.getString("custom","{}")?:"{}")
        return o.keys().asSequence().map{"custom:$it" to o.getString(it)}.toList()
    }
    private fun customLibrary(){
        val items=library();val list=ListView(this);list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,items.map{it.second})
        val d=AlertDialog.Builder(this).setTitle("Custom Azan").setMessage(if(items.isEmpty())"No custom sounds yet" else "Hold a sound to delete it").setView(list).setPositiveButton("Add audio"){_,_->customFor=-1;openPicker()}.setNegativeButton("Close",null).create()
        list.setOnItemLongClickListener{_,_,i,_->val key=items[i].first.removePrefix("custom:");AlertDialog.Builder(this).setTitle("Delete ${items[i].second}").setPositiveButton("Delete"){_,_->
            val o=JSONObject(p.getString("custom","{}")?:"{}");o.remove(key);val e=p.edit().putString("custom",o.toString());for(j in 0..4)if(p.getString("sound$j","")==items[i].first)e.remove("sound$j");e.apply();File(createDeviceProtectedStorageContext().filesDir,key).delete();d.dismiss();customLibrary()
        }.setNegativeButton("Cancel",null).show();true}
        list.setOnItemClickListener{_,_,i,_->preview(items[i].first)};d.show()
    }
    private fun preview(sound:String){try{startForegroundService(Intent(this,AzanService::class.java).putExtra("preview",sound))}catch(e:Exception){Diagnostics.error(this,"Preview Azan",e)}}
    private fun prayerOptions(i:Int){
        val name=PrayerData.names[i];val view=LinearLayout(this).apply{orientation=1;setPadding(20,6,20,8)}
        val on=Switch(this).apply{text="$name ON";isChecked=p.getBoolean("on$i",false)};view.addView(on)
        var sound=AzanChoices.read(this,i)
        var duration=p.getInt("duration$i",0)
        var delay=p.getInt("delay$i",0)
        fun action(t:String,fn:()->Unit)=Button(this).apply{text=t;isAllCaps=false;view.addView(this);setOnClickListener{fn()}}
        fun all()=AzanChoices.full(i)+AzanChoices.short+AzanChoices.alerts+library()
        fun soundLabel()=all().firstOrNull{it.first==sound}?.second?:"Azan"
        lateinit var select:Button
        select=action("Select Azan  ${soundLabel()}"){
            AlertDialog.Builder(this).setTitle("Select Azan").setItems(arrayOf("Full Azan","Short Azan","By Notification")){_,cat->
                val items=when(cat){0->AzanChoices.full(i)+library();1->AzanChoices.short;else->AzanChoices.alerts}
                AlertDialog.Builder(this).setTitle(listOf("Full Azan","Short Azan","By Notification")[cat]).setItems(items.map{it.second}.toTypedArray()){_,j->sound=items[j].first;select.text="Select Azan  ${soundLabel()}"}.setNegativeButton("Cancel",null).show()
            }.setNegativeButton("Cancel",null).show()
        }
        var requested=0L
        lateinit var previewButton:Button
        previewButton=action("Play Preview"){
            if(requested!=0L){AzanService.stopPreview(this,requested);requested=0;previewButton.text="Play Preview"}
            else { requested=SystemClock.elapsedRealtimeNanos();val id=requested
                try{startForegroundService(Intent(this,AzanService::class.java).putExtra("preview",sound).putExtra("preview_id",id).putExtra("preview_prayer",i));previewButton.text="Stop Preview";val began=SystemClock.elapsedRealtime()
                    handler.postDelayed(object:Runnable{override fun run(){if(requested!=id||isDestroyed)return;if(AzanService.previewId!=id && SystemClock.elapsedRealtime()-began>1500){requested=0;previewButton.text="Play Preview"}else handler.postDelayed(this,250)}},250)
                }catch(e:Exception){requested=0;Diagnostics.error(this,"Azan preview",e)}
            }
        }
        lateinit var silent:Button
        fun silentLabel()=if(duration<=0)"Silent After Azan Off" else "Silent After Azan $duration minutes"
        silent=action(silentLabel()){
            fun chooseDuration(){
                val presets=listOf(0)+(1..10).toList()+listOf(30,40,60);val extras=customSilent();val nums=(presets+extras).distinct();val options=nums.map{if(it==0)"Off" else "${it/60} h ${it%60} min"}+"Custom"
                val pick=AlertDialog.Builder(this).setTitle("Silent After Azan").setItems(options.toTypedArray()){_,n->if(n<nums.size){duration=nums[n];delay=0;silent.text=silentLabel()}else{
                    val fields=LinearLayout(this).apply{orientation=1};val h=EditText(this).apply{hint="Hour";inputType=2};val m=EditText(this).apply{hint="Minute";inputType=2};fields.addView(h);fields.addView(m)
                    val dialog=AlertDialog.Builder(this).setTitle("Custom").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("OK",null).show();dialog.getButton(-1).setOnClickListener{val hours=h.text.toString().toIntOrNull()?:0;val mins=m.text.toString().toIntOrNull()?:0;if(hours !in 0..23||mins !in 0..59||hours+mins==0){m.error="Enter a valid duration"}else{duration=hours*60+mins;delay=0;saveSilent((extras+duration).distinct());silent.text=silentLabel();dialog.dismiss();chooseDuration()}}
                }}.setNegativeButton("Cancel",null).show()
                pick.listView.setOnItemLongClickListener{_,_,n,_->val x=nums.getOrNull(n);if(x!=null&&x in extras){AlertDialog.Builder(this).setMessage("Delete custom duration?").setPositiveButton("Delete"){_,_->saveSilent(extras-x);pick.dismiss();chooseDuration()}.setNegativeButton("Cancel",null).show();true}else false}
            };chooseDuration()
        }
        val before=CheckBox(this).apply{text="Before Azan Notification";isChecked=p.getInt("before$i",0)>0};view.addView(before)
        val mins=Spinner(this).apply{adapter=ArrayAdapter(this@PrayerActivity,android.R.layout.simple_spinner_dropdown_item,listOf("1 minute","2 minutes","3 minutes"));setSelection((p.getInt("before$i",1)-1).coerceIn(0,2));visibility=if(before.isChecked)View.VISIBLE else View.GONE};view.addView(mins)
        before.setOnCheckedChangeListener{_,show->mins.visibility=if(show)View.VISIBLE else View.GONE}
        AlertDialog.Builder(this).setTitle("$name Settings").setView(ScrollView(this).apply{addView(view)}).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->
            p.edit().putBoolean("on$i",on.isChecked).putString("sound$i",sound).putInt("before$i",if(before.isChecked)mins.selectedItemPosition+1 else 0).putInt("delay$i",delay).putInt("duration$i",duration).apply();PrayerAlarms.refresh(this)
            if(duration>0 && !getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            if((before.isChecked||(on.isChecked&&sound.startsWith("alert:"))) && Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),23)
            else if((on.isChecked||before.isChecked) && !ExactDelivery.canExact(this) && Build.VERSION.SDK_INT>=31)open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))
        }.show().setOnDismissListener{if(requested!=0L)AzanService.stopPreview(this,requested)}
    }
    private fun openPicker(){try{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"),24)}catch(e:Exception){Diagnostics.error(this,"Custom audio picker",e);toast("No audio picker available.")}}
    override fun onActivityResult(r:Int,status:Int,result:Intent?){super.onActivityResult(r,status,result);if(r!=24||status!=RESULT_OK)return;val uri=result?.data?:return;val prayer=customFor
        fetch({
            val id="custom_"+UUID.randomUUID().toString();val out=File(createDeviceProtectedStorageContext().filesDir,id)
            val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}?:"Custom audio"
            try { contentResolver.openInputStream(uri)!!.use{input->out.outputStream().use{dst->val b=ByteArray(16384);var total=0L;while(true){val n=input.read(b);if(n<0)break;total+=n;require(total<=50L*1024*1024);dst.write(b,0,n)}}};require(out.length()>0) } catch(e:Exception){out.delete();throw e}
            val lib=JSONObject(p.getString("custom","{}")?:"{}");lib.put(id,name);p.edit().putString("custom",lib.toString()).apply();id
        }){id->if(prayer in 0..4){p.edit().putString("sound$prayer","custom:$id").apply();prayerOptions(prayer)}else customLibrary()}
    }
}
