package app.douvoice.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

internal data class Note(val id:Long,val time:Long,val body:String,val kept:Boolean,val plan:Boolean,val done:Boolean,val raw:String="",val everPinned:Boolean=false)
internal object VoiceBook {
    private const val CREATE = "CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT,stamp INTEGER NOT NULL,body TEXT NOT NULL,raw TEXT NOT NULL,kept INTEGER NOT NULL DEFAULT 0,plan INTEGER NOT NULL DEFAULT 0,done INTEGER NOT NULL DEFAULT 0,priority INTEGER NOT NULL DEFAULT 0,everPinned INTEGER NOT NULL DEFAULT 0)"
    private const val TRIM = "DELETE FROM notes WHERE kept=0 AND id IN (SELECT id FROM notes WHERE kept=0 ORDER BY id DESC LIMIT -1 OFFSET 100)"
    private const val INSERT = "INSERT INTO notes(stamp,body,raw,kept) VALUES(?,?,?,?)"
    private const val PREVIEW = "SELECT id,stamp,substr(body,1,160),kept,plan,done,everPinned FROM notes"
    private const val PLANS = " WHERE plan=1 ORDER BY done,priority DESC,id DESC"
    private const val OPEN_PLANS = " WHERE plan=1 AND done=0 ORDER BY priority DESC,id DESC LIMIT 10"
    private const val PIN = "UPDATE notes SET kept=1,everPinned=1 WHERE id=?"
    private const val RECENT = " WHERE kept=0 ORDER BY id DESC LIMIT 100"
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r,"VoiceNotes").apply { priority=Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    private var helper:SQLiteOpenHelper?=null
    var changed:(()->Unit)?=null
    private fun db(c:Context):SQLiteDatabase {
        if(helper==null) helper=object:SQLiteOpenHelper(c,"voice-notes.db",null,2) {
            override fun onCreate(d:SQLiteDatabase) {
                d.execSQL(CREATE)
                d.execSQL("CREATE INDEX keep_order ON notes(kept,id DESC)")
                d.execSQL("CREATE INDEX plan_order ON notes(plan,done,priority DESC,id DESC)")
            }
            override fun onUpgrade(d:SQLiteDatabase,a:Int,b:Int) {
                if(a<2) d.execSQL("ALTER TABLE notes ADD COLUMN everPinned INTEGER NOT NULL DEFAULT 0")
            }
        }
        return helper!!.writableDatabase
    }
    private fun <T> run(c:Context, work:(SQLiteDatabase)->T, failed:()->Unit={}, finish:(T)->Unit) {
        val app=c.applicationContext
        io.execute {
            try {
                val result=work(db(app))
                main.post { finish(result) }
            } catch (_:Exception) {
                VoiceJournal.localFailure(app,VoiceJournal.Reason.STORAGE_FAILURE)
                main.post { failed(); Toast.makeText(app,"语音记录读写失败，请检查存储空间",Toast.LENGTH_LONG).show() }
            }
        }
    }
    private fun write(c:Context,after:()->Unit={},failed:()->Unit={},trim:Boolean=false,block:(SQLiteDatabase)->Unit) {
        run(c,{ d ->
            d.beginTransaction()
            try { block(d); if(trim) d.execSQL(TRIM); d.setTransactionSuccessful() }
            finally { d.endTransaction() }
        },failed) { changed?.invoke(); after() }
    }
    // Only the serial database queue accesses the generated row number.
    class Draft { internal var id=0L }
    private const val FINALIZE = "UPDATE notes SET body=?,raw=body WHERE id=? AND raw='' AND body<>?"
    private const val EDIT = "UPDATE notes SET raw=CASE WHEN raw='' THEN body ELSE raw END,body=?,kept=1 WHERE id=?"
    fun begin(c:Context,text:String):Draft {
        val draft=Draft()
        val now=System.currentTimeMillis()
        run(c,{ d ->
            d.beginTransaction()
            val row = try {
                val id = d.compileStatement(INSERT).use {
                    it.bindLong(1,now); it.bindString(2,text); it.bindString(3,""); it.bindLong(4,0)
                    it.executeInsert()
                }
                d.execSQL(TRIM)
                d.setTransactionSuccessful()
                id
            } finally { d.endTransaction() }
            // Publish the id only after commit. A rollback must never redirect a later result.
            draft.id=row
        }) {
            changed?.invoke()
        }
        return draft
    }
    fun complete(c:Context,draft:Draft?,raw:String,r:PolishResult) {
        if(draft==null) return
        val value=if(r.fill && r.text.isNotEmpty()) r.text else raw
        run(c,{ d ->
            when {
                draft.id<=0 -> {
                    d.beginTransaction()
                    val row=try {
                        val id=d.compileStatement(INSERT).use { stmt ->
                            stmt.bindLong(1,System.currentTimeMillis());stmt.bindString(2,value)
                            stmt.bindString(3,if(value==raw)"" else raw);stmt.bindLong(4,0);stmt.executeInsert()
                        }
                        d.execSQL(TRIM)
                        d.setTransactionSuccessful()
                        id
                    } finally { d.endTransaction() }
                    draft.id=row
                    true
                }
                value==raw -> false
                else -> d.compileStatement(FINALIZE).use {
                    it.bindString(1,value); it.bindLong(2,draft.id); it.bindString(3,value)
                    it.executeUpdateDelete()>0
                }
            }
        }) { updated -> if(updated)changed?.invoke() }
    }
    fun discard(c:Context,draft:Draft?) {
        if(draft!=null) write(c){it.execSQL("DELETE FROM notes WHERE id=? AND kept=0 AND raw=''",arrayOf(draft.id))}
    }
    fun save(c:Context,id:Long?,text:String,failed:()->Unit,after:(Boolean)->Unit) {
        var saved=false
        write(c,{after(saved)},failed) { d ->
            if(id==null) {
                d.execSQL(INSERT,arrayOf<Any>(System.currentTimeMillis(),text,"",1))
                saved=true
            } else d.compileStatement(EDIT).use { stmt ->
                stmt.bindString(1,text);stmt.bindLong(2,id);saved=stmt.executeUpdateDelete()==1
            }
        }
    }
    enum class Action(val sql:String) {
        PLAN("UPDATE notes SET plan=1,kept=1,done=0,priority=(SELECT coalesce(max(priority),0)+1 FROM notes WHERE plan=1 AND done=0) WHERE id=?"),
        TOP("UPDATE notes SET priority=(SELECT coalesce(max(priority),0)+1 FROM notes WHERE plan=1 AND done=0),done=0 WHERE id=? AND plan=1"),
        REMOVE("UPDATE notes SET plan=0,done=0 WHERE id=?"),
        TOGGLE("UPDATE notes SET done=1-done WHERE id=?"),
        UNKEEP("UPDATE notes SET kept=0 WHERE id=? AND plan=0 AND everPinned=0"),
        KEEP("UPDATE notes SET kept=1 WHERE id=?"),
        DELETE("DELETE FROM notes WHERE id=?")
    }
    /** Same committed row; a pin never inserts a duplicate or modifies dictated text. */
    fun pin(c:Context,draft:Draft?,after:(Long?)->Unit) {
        if(draft==null){after(null);return}
        var saved:Long?=null
        write(c,{after(saved)},{after(null)}) { d ->
            if(draft.id>0) d.compileStatement(PIN).use {
                it.bindLong(1,draft.id);if(it.executeUpdateDelete()==1)saved=draft.id
            }
        }
    }
    fun action(c:Context,id:Long,a:Action)=write(c,after={if(a==Action.DELETE)Bubble.instance?.removePinnedRow(id)},trim=a==Action.UNKEEP){it.execSQL(a.sql,arrayOf(id))}
    private fun SQLiteDatabase.notes(sql:String,vararg args:String):List<Note> = rawQuery(sql,args).use { cursor ->
        val rows=ArrayList<Note>()
        while(cursor.moveToNext()) with(cursor) {
            rows.add(Note(getLong(0),getLong(1),getString(2),getInt(3)!=0,getInt(4)!=0,getInt(5)!=0,
                if(columnCount>7) getString(7) else "",getInt(6)!=0))
        }
        rows
    }
    fun full(c:Context,id:Long,show:(Note)->Unit)=run(c,{
        it.notes("SELECT id,stamp,body,kept,plan,done,everPinned,raw FROM notes WHERE id=?",id.toString()).firstOrNull()
    }) { if(it!=null) show(it) else Toast.makeText(c.applicationContext,"记录已移除，请刷新列表",Toast.LENGTH_SHORT).show() }
    fun list(c:Context,mode:Int,q:String,limit:Int,skip:()->Boolean,show:(Pair<List<Note>,List<Note>>)->Unit)=run(c,{ d ->
        if(skip()) return@run null
        val plans=if(mode==0 && q.isEmpty()) d.notes(PREVIEW+OPEN_PLANS) else emptyList()
        val filter=when(mode){1->"plan=1";2->"kept=1";3->"1";else->"1"}
        val rows=when {
            q.isNotEmpty()->d.notes(PREVIEW+" WHERE "+filter+" AND instr(lower(body),lower(?))>0 ORDER BY id DESC LIMIT ?",q,limit.toString())
            mode==1->d.notes(PREVIEW+PLANS+" LIMIT ?",limit.toString())
            mode==2->d.notes(PREVIEW+" WHERE kept=1 ORDER BY id DESC LIMIT ?",limit.toString())
            mode==3->d.notes(PREVIEW+" ORDER BY id DESC LIMIT ?",limit.toString())
            else->d.notes(PREVIEW+RECENT)
        }
        plans to rows
    }) { if(it!=null)show(it) }
}
