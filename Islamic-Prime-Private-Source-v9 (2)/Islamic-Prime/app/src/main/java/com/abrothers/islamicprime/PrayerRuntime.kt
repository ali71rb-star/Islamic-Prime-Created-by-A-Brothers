@file:Suppress("DEPRECATION")
package com.abrothers.islamicprime
import android.app.*
import android.app.job.*
import android.content.*
import android.media.*
import android.os.*
import android.net.Uri
import java.time.*
import java.io.File
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
internal object PrayerAlarms {
    private fun token(c:Context,id:Int,at:Long?=null, lookup:Boolean=at==null):PendingIntent? {
        val intent=Intent(c,PrayerReceiver::class.java).setAction("com.abrothers.islamicprime.PRAYER.$id").putExtra("id",id)
        if(at!=null)intent.setData(Uri.parse("prayer://$id/$at")).putExtra("at",at)
        return PendingIntent.getBroadcast(c,950+id,intent,PendingIntent.FLAG_IMMUTABLE or if(lookup)PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT)
    }
    fun timer(c:Context,id:Int,at:Long?) {
        val alarm=c.getSystemService(AlarmManager::class.java)?:return
        val prefs=PrayerData.prefs(c);val old=prefs.getLong("timer$id",0L)
        if(old!=0L && old!=at){token(c,id,old,true)?.let{alarm.cancel(it);it.cancel()};prefs.edit().remove("timer$id").apply()}
        token(c,id)?.let{alarm.cancel(it);it.cancel()}
        if(at==null || !ExactDelivery.canExact(c))return
        try { if(id!=5) ExactDelivery.arm(c,alarm,at,token(c,id,at)!!) else alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,token(c,id,at)!!);prefs.edit().putLong("timer$id",at).apply() } catch(e:Exception){Diagnostics.error(c,"Scheduling prayer event $id",e)}
    }
    private fun next(c:Context,i:Int):List<Instant>{
        val city=PrayerData.city(c)?:return emptyList();val day=PrayerData.today(city);val rows=PrayerData.rows(c);val p=PrayerData.prefs(c)
        return (0L..2L).mapNotNull{n->val d=day.plusDays(n);val row=rows.optJSONArray(d.toString())?:return@mapNotNull null;d.atStartOfDay().plusSeconds(PrayerData.second(row,i,p.getBoolean("shafi",false)).toLong()).toInstant(PrayerData.zone(city,d))}
    }
    @Synchronized fun refresh(c:Context){
        try {
            val city=PrayerData.city(c)?:return
            val now=Instant.now(); val day=PrayerData.today(city); val rows=PrayerData.rows(c);val p=PrayerData.prefs(c)
            for(i in 0..4){
                val events=if(p.getBoolean("on$i",false))next(c,i) else emptyList()
                val main=events.firstOrNull{it>now};timer(c,i,main?.toEpochMilli())
                val minutes=p.getInt("before$i",0)
                val before=if(minutes in 1..3)next(c,i).map{it.minusSeconds(minutes*60L)}.firstOrNull{it>now} else null
                timer(c,i+10,before?.toEpochMilli())
            }
            val tomorrow=day.plusDays(1);timer(c,5,tomorrow.atTime(0,1).toInstant(PrayerData.zone(city,tomorrow)).toEpochMilli())
            val until=p.getLong("restore",0L)
            if(until>0L) {
                val nowMs=now.toEpochMilli()
                if(until<=nowMs) restore(c) else timer(c,7,until)
            }
            val start=p.getLong("silent_start",0L); val end=p.getLong("silent_end",0L)
            if(start>0L && end>now.toEpochMilli()) {
                if(start<=now.toEpochMilli()) silence(c,end) else timer(c,6,start)
            } else if(start>0L) clearSilenceStart(c)
        } catch(e:Exception){Diagnostics.error(c,"Prayer alarm refresh",e)}
    }
    fun scheduleSilent(c:Context,i:Int,now:Long){
        val p=PrayerData.prefs(c);val duration=p.getInt("duration$i",0);if(duration<=0)return
        val start=now+p.getInt("delay$i",0)*60000L
        val end=start+duration*60000L
        p.edit().putLong("silent_start",start).putLong("silent_end",end).commit()
        if(start<=System.currentTimeMillis())silence(c,end) else timer(c,6,start)
    }
    private fun clearSilenceStart(c:Context){PrayerData.prefs(c).edit().remove("silent_start").remove("silent_end").commit();timer(c,6,null)}
    fun silence(c:Context,until:Long){
        clearSilenceStart(c)
        val nm=c.getSystemService(NotificationManager::class.java)?:return
        if(!nm.isNotificationPolicyAccessGranted){ Diagnostics.error(c,"Silent After Azan: Do Not Disturb access is missing");return }
        val p=PrayerData.prefs(c); val previous=p.getLong("restore",0L)
        val end=maxOf(until,previous)
        if(end<=System.currentTimeMillis())return
        try {
            val prior=if(previous>0) p.getInt("prior",NotificationManager.INTERRUPTION_FILTER_ALL) else nm.currentInterruptionFilter
            p.edit().putInt("prior",prior).putLong("restore",end).commit()
            timer(c,7,end)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        } catch(e:Exception){Diagnostics.error(c,"Silent After Azan",e)}
    }
    fun restore(c:Context){
        val p=PrayerData.prefs(c);val nm=c.getSystemService(NotificationManager::class.java)?:return
        try {
            if(!nm.isNotificationPolicyAccessGranted){Diagnostics.error(c,"Do Not Disturb restore: permission missing");return}
            if(Build.VERSION.SDK_INT>=35) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            else if(nm.currentInterruptionFilter==NotificationManager.INTERRUPTION_FILTER_NONE) nm.setInterruptionFilter(p.getInt("prior",NotificationManager.INTERRUPTION_FILTER_ALL).let { if(it in 1..4) it else 1 })
            p.edit().remove("restore").remove("prior").commit();timer(c,7,null)
        } catch(e:Exception){Diagnostics.error(c,"Do Not Disturb restore",e)}
    }
}
class PrayerReceiver:BroadcastReceiver(){
    override fun onReceive(c:Context,intent:Intent){
        val i=intent.getIntExtra("id",-1);val at=intent.getLongExtra("at",0L)
        try {
            when(i){
                in 0..4 -> {
                    val now=System.currentTimeMillis();val p=PrayerData.prefs(c)
                    if(p.getBoolean("on$i",false) && now-at in 0L..180000L && at>p.getLong("last$i",0L)) {
                        c.startForegroundService(Intent(c,AzanService::class.java).putExtra("prayer",i))
                        p.edit().putLong("last$i",at).commit()
                        Diagnostics.error(c,"Azan alarm for ${PrayerData.names[i]} fired ${(now-at)/1000}s after its time")
                    } else if(now-at>180000L) Diagnostics.error(c,"${PrayerData.names[i]} alarm delivered ${(now-at)/1000}s late; skipped")
                    else Diagnostics.error(c,"Azan alarm for ${PrayerData.names[i]} ignored: "+(if(!p.getBoolean("on$i",false))"azan is turned off for this prayer" else "this time was already handled"))
                    PrayerAlarms.refresh(c)
                }
                in 10..14 -> {
                    val j=i-10;val p=PrayerData.prefs(c);val now=System.currentTimeMillis()
                    if(p.getInt("before$j",0) in 1..3 && now-at in 0L until p.getInt("before$j",0)*60000L && at>p.getLong("last_before$j",0L)) {
                        if(PrayerNotice.post(c,100+j,"${PrayerData.names[j]} in ${p.getInt("before$j",0)} min"))p.edit().putLong("last_before$j",at).apply()
                    }else if(now-at>30000L)Diagnostics.error(c,"Before Azan alert delivered late for ${PrayerData.names[j]}")
                    PrayerAlarms.refresh(c)
                }
                5 -> { Recovery.ensure(c); Recovery.fetchSoon(c);PrayerAlarms.refresh(c) }
                6,7 -> PrayerAlarms.refresh(c)
            }
        } catch(e:Exception){Diagnostics.error(c,"Prayer background event $i",e);PrayerAlarms.refresh(c)}
    }
}
internal object Recovery {
    fun ensure(c:Context){
        val js=c.getSystemService(JobScheduler::class.java)?:return
        try {
            if(js.getPendingJob(781)!=null) js.cancel(781)
            if(js.getPendingJob(782)!=null) js.cancel(782)
            if(js.getPendingJob(791)==null) js.schedule(JobInfo.Builder(791,ComponentName(c,RecoveryJob::class.java)).setPeriodic(3600000L,900000L).setPersisted(true).build())
            if(js.getPendingJob(792)==null) js.schedule(JobInfo.Builder(792,ComponentName(c,RecoveryJob::class.java)).setPeriodic(6*3600000L,3600000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true).build())
        }catch(e:Exception){Diagnostics.error(c,"Background watchdog setup",e)}
    }
    fun fetchSoon(c:Context){try { c.getSystemService(JobScheduler::class.java)?.schedule(JobInfo.Builder(783,ComponentName(c,RecoveryJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setBackoffCriteria(15*60000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build()) } catch(e:Exception){Diagnostics.error(c,"Daily refresh job setup",e)}}
}
class RecoveryJob:JobService(){
    override fun onStartJob(params:JobParameters):Boolean {
        try { PrayerAlarms.refresh(this) }catch(e:Exception){Diagnostics.error(this,"Background watchdog",e)}
        if(params.jobId==791 || PrayerData.city(this)==null)return false
        PrayerData.pool.execute {
            var retry=false
            try{ PrayerData.refresh(this) }catch(e:Exception){Diagnostics.error(this,"Automatic prayer refresh",e);retry=params.jobId==783}
            jobFinished(params,retry)
        }
        return true
    }
    override fun onStopJob(params:JobParameters)=true
}
class AzanService:Service(){
    companion object {
        @Volatile var volumeStop=false
        @Volatile var playing=false
        @Volatile var previewId=0L
        fun stopPreview(c:Context,id:Long){ try{c.startService(Intent(c,AzanService::class.java).setAction(STOP).putExtra("only_preview",id))}catch(e:Exception){Diagnostics.error(c,"Stop preview",e)} }
        fun stop(c:Context){ c.startService(Intent(c,AzanService::class.java).setAction(STOP)) }
        const val STOP="com.abrothers.islamicprime.STOP_AZAN"
        const val CHANNEL="azan_playback"
    }
    private var player:MediaPlayer?=null
    private var tts:TextToSpeech?=null
    private var tone:ToneGenerator?=null
    private var alertGeneration=0
    private var index=-1
    private var beginning=0L
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val handler=Handler(Looper.getMainLooper())
    private var musicVolume=0
    private var ringVolume=0
    private var finished=false
    private var soundName=""
    private var label=""
    private var startedAt=0L
    private val checkVolume=object:Runnable{
        override fun run(){
            if(volumeStop && playing && (audio.getStreamVolume(AudioManager.STREAM_MUSIC)!=musicVolume || audio.getStreamVolume(AudioManager.STREAM_RING)!=ringVolume)) { complete(true,"volume key pressed");return }
            if(volumeStop)handler.postDelayed(this,120L)
        }
    }
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(i:Intent?,f:Int,id:Int):Int {
        if(i?.action==STOP){ val only=i.getLongExtra("only_preview",0L);if(only==0L||only==previewId)complete(true,"stop requested by the notification or the app");return START_NOT_STICKY }
        if(playing)complete(false,"replaced by another azan or preview")
        finished=false;playing=true;index=i?.getIntExtra("prayer",-1)?:-1;beginning=0
        val preview=i?.getStringExtra("preview");previewId=i?.getLongExtra("preview_id",0L)?:0L
        try {
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL,"Azan playback",NotificationManager.IMPORTANCE_LOW).apply { setSound(null,null) })
            val stop=PendingIntent.getService(this,46,Intent(this,AzanService::class.java).setAction(STOP),PendingIntent.FLAG_IMMUTABLE)
            val n=Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setContentTitle(if(preview!=null)"Azan preview" else "${PrayerData.names[index]} Azan").setCategory(Notification.CATEGORY_SERVICE).setOngoing(true).addAction(Notification.Action.Builder(null,"Stop Azan",stop).build()).build()
            startForeground(46,n)
            val p=PrayerData.prefs(this)
            val sound=preview?:AzanChoices.read(this,index)
            soundName=sound;label=if(preview!=null)"preview" else PrayerData.names[index];startedAt=SystemClock.elapsedRealtime()
            Diagnostics.error(this,"Azan starting: $label sound=$sound")
            volumeStop=preview==null && p.getBoolean("globalVolume",p.getBoolean("volume$index",false))
            Playback.stop()
            if(sound.startsWith("alert:")){
                val j=if(index in 0..4)index else i?.getIntExtra("preview_prayer",-1)?:-1
                val label=if(j in 0..4)"It is time for the ${PrayerData.names[j]} Azan. It is time for ${PrayerData.names[j]} prayer." else "It is time for prayer"
                if(preview==null){beginning=System.currentTimeMillis();PrayerNotice.post(this,200+index,label)}
                playAlert(sound,label)
                return START_NOT_STICKY
            }
            val mp=MediaPlayer();player=mp
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK)
            if(sound.startsWith("custom:")) mp.setDataSource(File(createDeviceProtectedStorageContext().filesDir,sound.removePrefix("custom:")).absolutePath)
            else BundledAudio.attach(this,mp,"azan/$sound")
            mp.setOnPreparedListener {
                if(player!==it)return@setOnPreparedListener
                try { musicVolume=audio.getStreamVolume(AudioManager.STREAM_MUSIC);ringVolume=audio.getStreamVolume(AudioManager.STREAM_RING);it.start();beginning=System.currentTimeMillis(); if(volumeStop)handler.post(checkVolume) }
                catch(e:Exception){Diagnostics.error(this,"Azan playback start",e);complete(true,"playback could not start")}
            }
            mp.setOnCompletionListener { if(player===it) complete(true,"finished playing") }
            mp.setOnErrorListener { item,what,extra->Diagnostics.error(this,"Azan playback failed ($what/$extra)");if(player===item)complete(true,"player error $what/$extra");true }
            mp.prepareAsync()
        }catch(e:Exception){Diagnostics.error(this,"Azan setup",e);complete(true,"setup failed")}
        return START_NOT_STICKY
    }
    private fun playAlert(mode:String,line:String){
        val generation=++alertGeneration
        beginning=System.currentTimeMillis()
        if(volumeStop){musicVolume=audio.getStreamVolume(AudioManager.STREAM_MUSIC);ringVolume=audio.getStreamVolume(AudioManager.STREAM_RING);handler.post(checkVolume)}
        if(mode!="alert:tts"){tone=ToneGenerator(AudioManager.STREAM_MUSIC,70);tone?.startTone(ToneGenerator.TONE_PROP_ACK,550)}
        if(mode=="alert:beep"){handler.postDelayed({if(generation==alertGeneration)complete()},600);return}
        handler.postDelayed({
            if(generation!=alertGeneration)return@postDelayed
            tts=TextToSpeech(this){status->handler.post {
                if(generation!=alertGeneration)return@post
                if(status!=TextToSpeech.SUCCESS){Diagnostics.error(this,"Prayer text to speech engine unavailable");complete();return@post}
                val speech=tts?:return@post
                if(speech.setLanguage(java.util.Locale.ENGLISH)<0){Diagnostics.error(this,"Prayer text to speech voice unavailable");complete();return@post}
                speech.setOnUtteranceProgressListener(object:UtteranceProgressListener(){override fun onStart(id:String?){};override fun onDone(id:String?){handler.post{if(generation==alertGeneration)complete()}};override fun onError(id:String?){handler.post{if(generation==alertGeneration){Diagnostics.error(this@AzanService,"Prayer text to speech failed");complete()}}}})
                if(speech.speak(line,TextToSpeech.QUEUE_FLUSH,null,"prayer")==TextToSpeech.ERROR){Diagnostics.error(this,"Prayer text to speech could not start");complete()}
            }}
        },if(mode=="alert:both")600 else 0)
        handler.postDelayed({if(generation==alertGeneration){Diagnostics.error(this,"Prayer text to speech timed out");complete()}},15000)
    }
    private fun complete(stop:Boolean=true,reason:String="completed"){
        if(finished){if(stop)stopSelf();return}
        Diagnostics.error(this,"Azan ${label.ifEmpty{"service"}} ended: $reason"+(if(startedAt>0)" after ${(SystemClock.elapsedRealtime()-startedAt)/1000}s" else "")+" (sound $soundName)")
        finished=true;previewId=0L;alertGeneration++;tts?.stop();tts?.shutdown();tts=null;tone?.release();tone=null;playing=false;volumeStop=false;handler.removeCallbacks(checkVolume);player?.release();player=null
        if(beginning>0 && index in 0..4)PrayerAlarms.scheduleSilent(this,index,System.currentTimeMillis())
        beginning=0
        if(stop){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
    }
    override fun onDestroy(){complete(false,"service destroyed by Android");super.onDestroy()}
}
internal object PrayerNotice {
    private const val CH="prayer_alerts"
    private const val BEFORE="before_azan_alerts"
    fun post(c:Context,id:Int,text:String):Boolean=try {
        val nm=c.getSystemService(NotificationManager::class.java)
        val channel=if(id in 100..104)BEFORE else CH
        nm.createNotificationChannel(NotificationChannel(channel,if(channel==BEFORE)"Before Azan alerts" else "Prayer alerts",NotificationManager.IMPORTANCE_HIGH).apply{if(channel==CH)setSound(null,null)})
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(channel)?.importance==NotificationManager.IMPORTANCE_NONE){Diagnostics.error(c,"Prayer notification disabled in Android settings");false}
        else {val open=PendingIntent.getActivity(c,id,Intent(c,PrayerActivity::class.java),PendingIntent.FLAG_IMMUTABLE);nm.notify(id,Notification.Builder(c,channel).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Islamic Prime Created by A Brothers").setContentText(text).setWhen(System.currentTimeMillis()).setShowWhen(true).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).build());true}
    }catch(e:Exception){Diagnostics.error(c,"Prayer notification",e);false}
}
