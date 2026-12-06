package com.abrothers.islamicprime
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONObject
import java.time.LocalTime
import java.time.ZonedDateTime
internal object AlarmStore {
    private fun p(c:Context)=c.getSharedPreferences("alarm",0)
    private fun pending(c:Context)=PendingIntent.getBroadcast(c,611,Intent(c,AlarmReceiver::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun get(c:Context):JSONObject?=p(c).getString("alarm",null)?.let{runCatching{JSONObject(it)}.getOrNull()}
    fun save(c:Context,a:JSONObject){p(c).edit().putString("alarm",a.toString()).apply();schedule(c)}
    fun delete(c:Context){p(c).edit().remove("alarm").apply();c.getSystemService(AlarmManager::class.java).cancel(pending(c))}
    fun next(a:JSONObject,now:ZonedDateTime):ZonedDateTime{
        val days=a.optInt("days");val time=LocalTime.of(a.getInt("h"),a.getInt("m"),a.getInt("s"))
        for(d in 0L..7L){val day=now.toLocalDate().plusDays(d);val t=ZonedDateTime.of(day,time,now.zone);if(t.isAfter(now)&&(days==0||days and (1 shl (day.dayOfWeek.value%7))!=0))return t}
        return now.plusDays(1)
    }
    fun schedule(c:Context){val a=get(c)?:return;ExactDelivery.arm(c,c.getSystemService(AlarmManager::class.java),next(a,ZonedDateTime.now()).toInstant().toEpochMilli(),pending(c))}
}
class AlarmReceiver:BroadcastReceiver(){
    override fun onReceive(c:Context,i:Intent){
        val a=AlarmStore.get(c)?:return
        try{c.startForegroundService(Intent(c,AlarmService::class.java).putExtra("repeat",a.optInt("repeat",1)).putExtra("tone",a.optString("tone")))}catch(e:Exception){Diagnostics.error(c,"Alarm start",e)}
        if(a.optInt("days")==0)AlarmStore.delete(c) else AlarmStore.schedule(c)
    }
}
class AlarmService:Service(){
    companion object{const val STOP="com.abrothers.islamicprime.STOP_ALARM";const val CHANNEL="alarm_ring"}
    private var player:MediaPlayer?=null
    private var left=0
    private var tone:Uri=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    private var lock:PowerManager.WakeLock?=null
    override fun onBind(i:Intent?):IBinder?=null
    private fun open(u:Uri):MediaPlayer?=try{MediaPlayer().apply{setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());setDataSource(this@AlarmService,u)}}catch(e:Exception){Diagnostics.error(this,"Alarm ringtone $u",e);null}
    override fun onStartCommand(i:Intent?,f:Int,id:Int):Int{
        if(i?.action==STOP){finish();return START_NOT_STICKY}
        left=(i?.getIntExtra("repeat",1)?:1).coerceAtLeast(1)
        i?.getStringExtra("tone")?.takeIf{it.isNotBlank()}?.let{tone=Uri.parse(it)}
        val nm=getSystemService(NotificationManager::class.java);nm.createNotificationChannel(NotificationChannel(CHANNEL,"Alarm",NotificationManager.IMPORTANCE_HIGH))
        val stop=PendingIntent.getService(this,612,Intent(this,AlarmService::class.java).setAction(STOP),PendingIntent.FLAG_IMMUTABLE)
        val open=PendingIntent.getActivity(this,613,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_clock).setContentTitle("Alarm").setContentText("Tap Stop to dismiss").setOngoing(true).setCategory(Notification.CATEGORY_ALARM).setContentIntent(open).addAction(Notification.Action.Builder(Icon.createWithResource(this,R.drawable.ic_clock),"Stop",stop).build()).build()
        startForeground(612,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        lock?.let{if(it.isHeld)it.release()}
        lock=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"islamicprime:alarm").apply{acquire(15*60000L)}
        ring();return START_NOT_STICKY
    }
    private fun ring(){
        if(left<=0){finish();return}
        left--
        val mp=open(tone)?:open(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
        if(mp==null){finish();return}
        player=mp
        mp.setOnCompletionListener{it.release();if(player===it)player=null;ring()}
        mp.setOnErrorListener{it,_,_->it.release();if(player===it)player=null;finish();true}
        mp.setOnPreparedListener{it.start()}
        try{mp.prepareAsync()}catch(e:Exception){Diagnostics.error(this,"Alarm prepare",e);finish()}
    }
    private fun finish(){
        left=0;player?.let{try{it.stop()}catch(_:Exception){};it.release()};player=null
        lock?.let{if(it.isHeld)it.release()};lock=null
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onDestroy(){player?.release();player=null;lock?.let{if(it.isHeld)it.release()};super.onDestroy()}
}
