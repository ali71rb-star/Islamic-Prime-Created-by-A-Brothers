package com.abrothers.islamicprime

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.widget.SeekBar
import android.widget.TextView

class QuietText(c:Context):TextView(c){
    override fun notifyViewAccessibilityStateChangedIfNeeded(changeType:Int){if(changeType!=AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT)super.notifyViewAccessibilityStateChangedIfNeeded(changeType)}
}

class QuietSeek(c:Context):SeekBar(c){
    var loud=false
    override fun sendAccessibilityEvent(eventType:Int){if(eventType!=AccessibilityEvent.TYPE_VIEW_SELECTED||loud)super.sendAccessibilityEvent(eventType)}
}
