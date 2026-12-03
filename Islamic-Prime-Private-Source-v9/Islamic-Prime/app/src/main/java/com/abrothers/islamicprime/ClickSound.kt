package com.abrothers.islamicprime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

internal object ClickSound {
    private var pool:SoundPool?=null
    private var id=0
    private var ready=false
    private var pending=false
    fun load(c:Context){
        if(pool!=null)return
        pool=SoundPool.Builder().setMaxStreams(1).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build().also{p->
            p.setOnLoadCompleteListener{s,i,status->if(status==0){ready=true;if(pending){pending=false;s.play(i,1f,1f,1,0,1f)}}}
            id=p.load(c.applicationContext,R.raw.click_sound,1)
        }
    }
    fun play(c:Context){load(c);val p=pool?:return;if(ready)p.play(id,1f,1f,1,0,1f) else pending=true}
}
