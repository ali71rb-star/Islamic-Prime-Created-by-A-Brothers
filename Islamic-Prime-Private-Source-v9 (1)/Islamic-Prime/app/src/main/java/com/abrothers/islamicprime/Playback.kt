package com.abrothers.islamicprime
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
internal object Playback {
    private val handler = Handler(Looper.getMainLooper())
    private var active: Session? = null
    fun stop() { active?.finish() }
    fun play(context: Context, clips: List<String>, finished: (() -> Unit)? = null) {
        stop()
        val session = Session(context.applicationContext,clips,finished)
        active = session
        session.start()
    }
    private class Session(val context: Context, val clips: List<String>, val finished: (() -> Unit)?) {
        private var index = 0
        private var player: MediaPlayer? = null
        private var queued: MediaPlayer? = null
        private var ready = false
        private var done = false
        private val timeout = Runnable { Diagnostics.error(context,"Audio timeout");finish() }
        fun start() { handler.postDelayed(timeout,8500L); prepareNext() }
        private fun prepareNext() {
            if(done || queued!=null)return
            if(index>=clips.size){if(player==null)finish();return}
            val clip=clips[index++];ready=false
            try {
                val mp=MediaPlayer();queued=mp
                mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                BundledAudio.attach(context,mp,clip)
                mp.setOnPreparedListener { if(!done && queued===it){ready=true;if(player==null) startQueued()} }
                mp.setOnCompletionListener { if(player===it){it.release();player=null;if(ready) startQueued() else if(queued==null) prepareNext()} }
                mp.setOnErrorListener { item,what,extra->
                    Diagnostics.error(context,"Audio failed: $clip ($what/$extra)")
                    if(player===item){item.release();player=null;if(ready)startQueued() else if(queued==null)prepareNext()}
                    else if(queued===item){item.release();queued=null;ready=false;prepareNext()};true
                }
                mp.prepareAsync()
            } catch(e:Exception){Diagnostics.error(context,"Audio setup: $clip",e);queued?.release();queued=null;ready=false;prepareNext()}
        }
        private fun startQueued(){
            val mp=queued?:return;queued=null;ready=false;player=mp
            try { mp.start();prepareNext() } catch(e:Exception){ Diagnostics.error(context,"Audio start",e);finish() }
        }
        fun finish() {
            if (done) return
            done = true
            handler.removeCallbacks(timeout)
            player?.release(); player = null
            queued?.release();queued=null
            if (active === this) active = null
            finished?.invoke()
        }
    }
}
