package com.abrothers.islamicprime
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
internal object RangePlayer {
    private val handler=Handler(Looper.getMainLooper())
    private var player:MediaPlayer?=null
    private var generation=0
    fun stop(){generation++;handler.removeCallbacksAndMessages(null);player?.let{try{it.stop()}catch(_:Exception){};it.release()};player=null}
    fun play(c:Context,clip:String,startMs:Int,endMs:Int,unavailable:()->Unit){
        stop();val id=generation
        try{
            val mp=MediaPlayer();player=mp
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            BundledAudio.attach(c.applicationContext,mp,clip)
            mp.setOnPreparedListener{if(id!=generation)return@setOnPreparedListener;if(startMs>=it.duration||endMs<=startMs){stop();unavailable();return@setOnPreparedListener};if(startMs<=0){it.start();watch(id,endMs)}else it.seekTo(startMs.toLong(),MediaPlayer.SEEK_CLOSEST)}
            mp.setOnSeekCompleteListener{if(id!=generation)return@setOnSeekCompleteListener;it.start();watch(id,endMs)}
            mp.setOnCompletionListener{if(id==generation)stop()}
            mp.setOnErrorListener{_,_,_->if(id==generation)stop();true}
            mp.prepareAsync()
        }catch(e:Exception){Diagnostics.error(c,"Range audio",e);stop()}
    }
    private fun watch(id:Int,endMs:Int){handler.postDelayed({if(id!=generation)return@postDelayed;val mp=player?:return@postDelayed;if(!mp.isPlaying||mp.currentPosition>=endMs)stop() else watch(id,endMs)},120)}
}
