package com.abrothers.islamicprime

import android.app.AlertDialog
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

open class DuasActivity:QuranActivity(){
    protected open val kalma=false
    private var kids=false
    private val items by lazy { val a=JSONArray(assets.open("devotional.json").bufferedReader().use{it.readText()}); (0 until a.length()).map{a.getJSONObject(it)}.filter{it.getBoolean("kalma")==kalma}.sortedBy{it.getString("name").lowercase(Locale.ROOT)} }
    private fun group()="devotional:${kalma}:${kids}"
    private fun name(x:JSONObject)=x.getString("name")
    private var inList=false
    override fun home(){releaseExternal();inList=false;page();val title=if(kalma)"Kalmay" else "Masnoon Duain";label(title,25)
        button(title){kids=false;listPage()};button("$title for Children"){kids=true;listPage()}
    }
    private fun listPage(){releaseExternal();inList=true;page();val title=if(kalma)"Kalmay" else "Masnoon Duain";label(title+if(kids)" for Children" else "",25)
        savedButtons(group()){listPage()};items.filter{it.getBoolean("child")==kids}.let{rows->rows.forEachIndexed{i,x->button(name(x)){options(rows,i)}}}
    }
    override fun onBackPressed(){if(inList&&!playerShowing())home() else super.onBackPressed()}
    private fun options(rows:List<JSONObject>,i:Int){val x=rows[i];AlertDialog.Builder(this).setTitle(name(x)).setItems(arrayOf("Word by Word","Full")){_,which->
        if(which==1){playExternal(group(),rows.map{name(it) to it.getString("full")},i){listPage()}} else {
            val a=x.getJSONArray("parts");val tracks=(0 until a.length()).map{val q=a.getJSONArray(it);"${name(x)} Part ${q.getInt(0)}" to q.getString(1)}
            AlertDialog.Builder(this).setTitle(name(x)).setItems(tracks.map{it.first}.toTypedArray()){_,j->playExternal(group(),tracks,j){listPage()}}.setNegativeButton("Cancel",null).show()
        }
    }.setNegativeButton("Cancel",null).show()}
}
class KalmaActivity:DuasActivity(){override val kalma=true}
