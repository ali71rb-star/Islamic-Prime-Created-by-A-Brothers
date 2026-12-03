package com.abrothers.islamicprime

import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.SeekBar

class QuietColumn(c:Context):LinearLayout(c){
    private fun muted(e:AccessibilityEvent)=e.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&e.contentChangeTypes==AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT
    override fun onRequestSendAccessibilityEvent(child:View,event:AccessibilityEvent):Boolean=!muted(event)&&super.onRequestSendAccessibilityEvent(child,event)
    override fun sendAccessibilityEventUnchecked(event:AccessibilityEvent){if(!muted(event))super.sendAccessibilityEventUnchecked(event)}
}

class QuietSeek(c:Context):SeekBar(c){
    var loud=false
    override fun sendAccessibilityEvent(eventType:Int){if(eventType!=AccessibilityEvent.TYPE_VIEW_SELECTED||loud)super.sendAccessibilityEvent(eventType)}
}
