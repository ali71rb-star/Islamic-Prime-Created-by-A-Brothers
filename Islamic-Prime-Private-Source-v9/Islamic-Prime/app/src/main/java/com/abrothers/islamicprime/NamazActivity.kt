package com.abrothers.islamicprime

import android.app.AlertDialog
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class NamazActivity:QuranActivity(){
    private val items by lazy { val a=JSONArray(assets.open("namaz.json").bufferedReader().use{it.readText()}); (0 until a.length()).map{a.getJSONObject(it)} }
    override fun home(){releaseExternal();page();label("Namaz",25);items.forEach{x->button(x.getString("name")){options(x)}}}
    private fun play(tracks:List<Pair<String,String>>,i:Int)=playExternal("devotional:namaz",tracks,i){home()}
    private fun options(x:JSONObject){val name=x.getString("name");val steps=x.getJSONArray("steps");val fa=x.getJSONArray("full")
        val fulls=(0 until fa.length()).map{val q=fa.getJSONArray(it);q.getString(0) to q.getString(1)}
        val tracks=(0 until steps.length()).map{val q=steps.getJSONArray(it);"${it+1}. ${q.getString(0)}" to q.getString(1)}
        fun full(){if(fulls.isEmpty())Toast.makeText(this,"$name audio will be added soon",Toast.LENGTH_SHORT).show() else if(fulls.size==1)play(fulls,0) else AlertDialog.Builder(this).setTitle(name).setItems(fulls.map{it.first}.toTypedArray()){_,j->play(fulls,j)}.setNegativeButton("Cancel",null).show()}
        if(tracks.isEmpty()){full();return}
        AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("Step by Step","Full")){_,which->
            if(which==1)full()
            else AlertDialog.Builder(this).setTitle(name).setItems(tracks.map{it.first}.toTypedArray()){_,j->play(tracks,j)}.setNegativeButton("Cancel",null).show()
        }.setNegativeButton("Cancel",null).show()}
}
