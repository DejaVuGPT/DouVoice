package app.douvoice.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

internal data class Note(val id:Long,val time:Long,val body:String,val kept:Boolean,val plan:Boolean,val done:Boolean,val raw:String="",val everPinned:Boolean=false,val modelBody:String="")
internal object VoiceBook {
    private const val CREATE = "CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT,stamp INTEGER NOT NULL,body TEXT NOT NULL,raw TEXT NOT NULL,kept INTEGER NOT NULL DEFAULT 0,plan INTEGER NOT NULL DEFAULT 0,done INTEGER NOT NULL DEFAULT 0,priority INTEGER NOT NULL DEFAULT 0,everPinned INTEGER NOT NULL DEFAULT 0,sourceKind INTEGER NOT NULL DEFAULT 0,modelBody TEXT NOT NULL DEFAULT '',learningVersion INTEGER NOT NULL DEFAULT 1,analyzedVersion INTEGER NOT NULL DEFAULT 0)"
    private const val CREATE_LEARNING = "CREATE TABLE IF NOT EXISTS learn_edits(noteId INTEGER PRIMARY KEY,stamp INTEGER NOT NULL,beforeText TEXT NOT NULL,afterText TEXT NOT NULL,rawText TEXT NOT NULL,known INTEGER NOT NULL)"
    private const val PRUNE_LEARNING = "DELETE FROM learn_edits WHERE noteId NOT IN (SELECT id FROM notes) OR noteId IN (SELECT noteId FROM learn_edits ORDER BY stamp DESC,noteId DESC LIMIT -1 OFFSET 120)"
    private const val TRIM = "DELETE FROM notes WHERE kept=0 AND id IN (SELECT id FROM notes WHERE kept=0 ORDER BY id DESC LIMIT -1 OFFSET ?)"
    fun capacity(c:Context)=Setup.prefs(c).getInt("recentCapacity",100).takeIf{it in listOf(100,500,1000)}?:100
    private const val INSERT = "INSERT INTO notes(stamp,body,raw,kept) VALUES(?,?,?,?)"
    private const val PREVIEW = "SELECT id,stamp,substr(body,1,160),kept,plan,done,everPinned FROM notes"
    private const val PLANS = " WHERE plan=1 ORDER BY done,priority DESC,id DESC"
    private const val OPEN_PLANS = " WHERE plan=1 AND done=0 ORDER BY priority DESC,id DESC LIMIT 3"
    private const val PIN = "UPDATE notes SET kept=1,everPinned=1 WHERE id=?"
    private const val RECENT = " ORDER BY id DESC LIMIT ?"
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r,"VoiceNotes").apply { priority=Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    private var helper:SQLiteOpenHelper?=null
    var changed:(()->Unit)?=null
    private fun db(c:Context):SQLiteDatabase {
        if(helper==null) helper=object:SQLiteOpenHelper(c,"voice-notes.db",null,4) {
            override fun onCreate(d:SQLiteDatabase) {
                d.execSQL(CREATE)
                d.execSQL(CREATE_LEARNING)
                d.execSQL("CREATE INDEX keep_order ON notes(kept,id DESC)")
                d.execSQL("CREATE INDEX plan_order ON notes(plan,done,priority DESC,id DESC)")
            }
            override fun onUpgrade(d:SQLiteDatabase,a:Int,b:Int) {
                if(a<2) d.execSQL("ALTER TABLE notes ADD COLUMN everPinned INTEGER NOT NULL DEFAULT 0")
                if(a<3){
                    d.execSQL("ALTER TABLE notes ADD COLUMN sourceKind INTEGER NOT NULL DEFAULT 0")
                    d.execSQL("ALTER TABLE notes ADD COLUMN modelBody TEXT NOT NULL DEFAULT ''")
                    d.execSQL(CREATE_LEARNING)
                }
                if(a<4){
                    d.execSQL("ALTER TABLE notes ADD COLUMN learningVersion INTEGER NOT NULL DEFAULT 1")
                    d.execSQL("ALTER TABLE notes ADD COLUMN analyzedVersion INTEGER NOT NULL DEFAULT 0")
                }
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
            try { block(d); if(trim) d.execSQL(TRIM,arrayOf(capacity(c))); d.execSQL(PRUNE_LEARNING); d.setTransactionSuccessful() }
            finally { d.endTransaction() }
        },failed) { LocalBackup.dirty(c); changed?.invoke(); after() }
    }
    private const val ARCHIVE_ROWS="SELECT stamp,body,raw,modelBody,plan,done,priority,everPinned FROM notes WHERE kept=1 ORDER BY id"
    private const val IMPORT_ROW="INSERT INTO notes(stamp,body,raw,modelBody,plan,done,priority,everPinned,kept,sourceKind) VALUES(?,?,?,?,?,?,?,?,1,3)"
    private fun words(c:Context):MemoArchive {
        val p=Setup.prefs(c).all
        return MemoArchive(emptyList(),p["vocab"] as? String ?: "",
            TermCorrections.read(p[TermCorrections.PREF] as? String ?: "[]"),
            LearningRules.read(p[LearningStore.PREF] as? String ?: "[]"))
    }
    fun snapshot(c:Context,failed:()->Unit,finish:(MemoArchive)->Unit)=run(c,{d->
        val list=ArrayList<SavedMemo>()
        d.rawQuery(ARCHIVE_ROWS,null).use{cur->while(cur.moveToNext())with(cur){
            list.add(SavedMemo(getLong(0),getString(1),getString(2),getString(3),getInt(4)!=0,getInt(5)!=0,getLong(6),getInt(7)!=0))
        }}
        words(c).copy(notes=list)
    },failed,finish)
    fun restore(c:Context,archive:MemoArchive,done:(Int,Int)->Unit,failed:()->Unit){
        val app=c.applicationContext
        var added=0
        var terms=0
        write(app,{done(added,terms)},failed){d->
            val current=words(app)
            val merged=archive.mergeWords(current)
            terms=merged.words-current.words
            val existing=HashMap<Pair<Long,String>,Int>()
            d.rawQuery("SELECT stamp,body FROM notes WHERE kept=1",null).use{cur->
                while(cur.moveToNext()){
                    val key=cur.getLong(0) to cur.getString(1)
                    existing[key]=(existing[key]?:0)+1
                }
            }
            for(n in archive.notes){
                val key=n.time to n.text
                val count=existing[key]?:0
                if(count>0){existing[key]=count-1;continue}
                d.execSQL(IMPORT_ROW,arrayOf<Any>(n.time,n.text,n.raw,n.draft,if(n.plan)1 else 0,if(n.done)1 else 0,n.priority,if(n.pinned)1 else 0))
                added++
            }
            if(terms>0)check(Setup.prefs(app).edit().putString("vocab",merged.vocab)
                .putString(TermCorrections.PREF,TermCorrections.encode(merged.manual))
                .putString(LearningStore.PREF,LearningRules.encode(merged.learned)).commit())
        }
    }
    // Only the serial database queue accesses the generated row number.
    class Draft { internal var id=0L }
    private const val FINALIZE = "UPDATE notes SET body=?,raw=body,learningVersion=learningVersion+1 WHERE id=? AND raw='' AND body<>?"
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
                d.execSQL("UPDATE notes SET sourceKind=1 WHERE id=?",arrayOf(id))
                d.execSQL(TRIM,arrayOf(capacity(c)));d.execSQL(PRUNE_LEARNING)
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
                        d.execSQL("UPDATE notes SET sourceKind=?,modelBody=? WHERE id=?",arrayOf<Any>(if(r.fill)2 else 4,if(r.fill)value else "",id))
                        d.execSQL(TRIM,arrayOf(capacity(c)));d.execSQL(PRUNE_LEARNING)
                        d.setTransactionSuccessful()
                        id
                    } finally { d.endTransaction() }
                    draft.id=row
                    true
                }
                else -> {
                    d.beginTransaction()
                    try {
                        val changed=if(value==raw)false else d.compileStatement(FINALIZE).use {
                            it.bindString(1,value);it.bindLong(2,draft.id);it.bindString(3,value);it.executeUpdateDelete()>0
                        }
                        // Do not mark an already human-edited or removed row as AI output.
                        d.execSQL("UPDATE notes SET sourceKind=?,modelBody=?,learningVersion=learningVersion+1 WHERE id=? AND sourceKind=1 AND body=? AND (raw='' OR raw=?) AND NOT EXISTS(SELECT 1 FROM learn_edits WHERE noteId=?)",
                            arrayOf<Any>(if(r.fill)2 else 4,if(r.fill)value else "",draft.id,value,raw,draft.id))
                        d.setTransactionSuccessful();changed
                    }finally{d.endTransaction()}
                }
            }
        }) { updated -> if(updated)changed?.invoke() }
    }
    fun discard(c:Context,draft:Draft?) {
        if(draft!=null) write(c){it.execSQL("DELETE FROM notes WHERE id=? AND kept=0 AND raw=''",arrayOf(draft.id))}
    }
    data class EditLearning(val expectedBody:String,val actualBefore:String)
    fun save(c:Context,id:Long?,text:String,failed:()->Unit,learning:EditLearning?=null,memoOriginal:String="",after:(Boolean)->Unit) {
        var saved=false
        write(c,{after(saved)},failed) { d ->
            if(id==null) {
                d.compileStatement(INSERT).use { stmt ->
                    stmt.bindLong(1,System.currentTimeMillis());stmt.bindString(2,text);stmt.bindString(3,if(memoOriginal==text)"" else memoOriginal);stmt.bindLong(4,1)
                    val row=stmt.executeInsert();saved=row>0
                    if(saved)d.execSQL("UPDATE notes SET sourceKind=3 WHERE id=?",arrayOf(row))
                }
            } else {
                var sample:LearningSample?=null
                val previous=d.rawQuery("SELECT body FROM notes WHERE id=?",arrayOf(id.toString())).use{cur->if(cur.moveToFirst())cur.getString(0)else null}
                if(learning!=null && text!=learning.actualBefore) {
                    d.rawQuery("SELECT body,raw,sourceKind,modelBody FROM notes WHERE id=?",arrayOf(id.toString())).use { cur->
                        if(cur.moveToFirst() && cur.getString(0)==learning.expectedBody && cur.getInt(2)!=3) {
                            val raw=if(cur.getInt(2)==0)"" else cur.getString(1).ifBlank { cur.getString(0) }
                            val known=cur.getInt(2)==2 && cur.getString(3).isNotBlank()
                            val prior=learning.actualBefore
                            if(prior.length<=6000 && text.length<=6000 && raw.length<=6000 &&
                                LearningRules.safeText(prior) && LearningRules.safeText(text) && LearningRules.safeText(raw))
                                sample=LearningSample(id,prior,text,raw,true,known)
                        }
                    }
                }
                d.compileStatement(EDIT).use { stmt ->
                    stmt.bindString(1,text);stmt.bindLong(2,id);saved=stmt.executeUpdateDelete()==1
                }
                if(saved && previous!=text)d.execSQL("UPDATE notes SET learningVersion=learningVersion+1 WHERE id=?",arrayOf(id))
                if(saved && sample!=null){
                    val x=sample!!
                    d.execSQL("INSERT OR REPLACE INTO learn_edits(noteId,stamp,beforeText,afterText,rawText,known) VALUES(?,?,?,?,?,?)",
                        arrayOf<Any>(x.id,System.currentTimeMillis(),x.before,x.after,x.raw,if(x.known)1 else 0))
                } else if(saved && previous!=text) {
                    // A sensitive or stale edit must never leave an obsolete learning pair active.
                    d.execSQL("DELETE FROM learn_edits WHERE noteId=?",arrayOf(id))
                }
            }
        }
    }
    private const val PENDING_EDITS = "SELECT e.noteId,e.beforeText,e.afterText,e.rawText,e.known,n.learningVersion FROM learn_edits e JOIN notes n ON n.id=e.noteId WHERE n.learningVersion!=n.analyzedVersion ORDER BY e.stamp DESC,e.noteId DESC"
    private const val PENDING_TERMS = "SELECT id,CASE WHEN raw<>'' THEN raw ELSE body END,raw,learningVersion FROM notes WHERE sourceKind NOT IN (1,3) AND learningVersion!=analyzedVersion AND id NOT IN (SELECT noteId FROM learn_edits) ORDER BY id DESC"
    private const val MARK_ANALYZED = "UPDATE notes SET analyzedVersion=? WHERE id=? AND learningVersion=?"
    private const val COUNT_ANALYZED = "SELECT count(*) FROM notes WHERE analyzedVersion>0 AND learningVersion=analyzedVersion"
    // Ignore unfinished, manual and unknown-origin records in retrospective lookup.
    private const val MEMORY = "SELECT id,stamp,CASE WHEN raw<>'' THEN raw ELSE body END FROM notes WHERE sourceKind IN (2,4) AND stamp>=? ORDER BY id DESC LIMIT 1000"
    fun learningMemory(c:Context,show:(LearningMemory)->Unit)=run(c,{d->
        val now=System.currentTimeMillis()
        val lines=ArrayList<MemoryLine>()
        d.rawQuery(MEMORY,arrayOf((now-LearningMemory.WINDOW).toString())).use{cur->
            while(cur.moveToNext()){
                val raw=cur.getString(2)
                if(!LearningRules.safeText(raw))continue
                val text=raw.take(180).trimEnd{it.isHighSurrogate()}
                if(!LearningRules.everyday(text))lines.add(MemoryLine(cur.getLong(0),cur.getLong(1),text))
            }
        }
        LearningMemory(lines,now)
    }){show(it)}
    data class LearningBatch(val inputs:List<LearningInput>,val pending:Int,val analyzed:Int)
    /** Only current, unprocessed revisions; prioritize human edits. No audio is read. */
    fun learning(c:Context,show:(LearningBatch)->Unit)=run(c,{d->
        val rows=ArrayList<LearningInput>()
        var pending=0
        fun add(sample:LearningSample){
            val input=LearningRules.input(sample)?:return
            pending++
            if(rows.size<LearningRules.SAMPLE_LIMIT)rows.add(input)
        }
        d.rawQuery(PENDING_EDITS,null).use{cur->
            while(cur.moveToNext())add(LearningSample(cur.getLong(0),cur.getString(1),cur.getString(2),cur.getString(3),true,cur.getInt(4)!=0,cur.getLong(5)))
        }
        d.rawQuery(PENDING_TERMS,null).use{cur->
            while(cur.moveToNext())add(LearningSample(cur.getLong(0),"",cur.getString(1),cur.getString(2),false,false,cur.getLong(3)))
        }
        val analyzed=d.rawQuery(COUNT_ANALYZED,null).use{if(it.moveToFirst())it.getInt(0)else 0}
        LearningBatch(rows,pending,analyzed)
    }){show(it)}
    /** A late analysis cannot hide a record the user edited while it was running. */
    fun markAnalyzed(c:Context,inputs:List<LearningInput>,failed:()->Unit,after:()->Unit)=write(c,after,failed){
        for(input in inputs)it.execSQL(MARK_ANALYZED,arrayOf(input.revision,input.id,input.revision))
    }
    /** A rate over retained completed records only; absence of an edit isn't proof of correctness. */
    fun learningStats(c:Context,show:(IntArray)->Unit)=run(c,{d->
        val now=System.currentTimeMillis();val week=7L*24*60*60*1000
        val out=IntArray(4)
        for(i in 0..1)d.rawQuery("SELECT count(*),coalesce(sum(CASE WHEN EXISTS(SELECT 1 FROM learn_edits WHERE noteId=notes.id) THEN 1 ELSE 0 END),0) FROM notes WHERE sourceKind=2 AND stamp>=? AND stamp<?",
            arrayOf((now-(i+1)*week).toString(),(now-i*week+if(i==0)1 else 0).toString())).use{
            if(it.moveToFirst()){out[i*2]=it.getInt(0);out[i*2+1]=it.getInt(1)}
        }
        out
    }){show(it)}
    fun clearLearning(c:Context,after:()->Unit)=write(c,after){it.execSQL("DELETE FROM learn_edits");it.execSQL("UPDATE notes SET analyzedVersion=0")}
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
    fun deleteSelected(c:Context,ids:Set<Long>,done:()->Unit,failed:()->Unit) {
        write(c,after={
            ids.forEach { Bubble.instance?.removePinnedRow(it) }
            done()
        },failed=failed){db->
            db.compileStatement(Action.DELETE.sql).use { statement->
                ids.forEach { id->
                    statement.bindLong(1,id)
                    statement.executeUpdateDelete()
                }
            }
        }
    }
    fun action(c:Context,id:Long,a:Action)=write(c,after={if(a==Action.DELETE)Bubble.instance?.removePinnedRow(id)},trim=a==Action.UNKEEP){it.execSQL(a.sql,arrayOf(id))}
    private fun SQLiteDatabase.notes(sql:String,vararg args:String):List<Note> = rawQuery(sql,args).use { cursor ->
        val rows=ArrayList<Note>()
        while(cursor.moveToNext()) with(cursor) {
            rows.add(Note(getLong(0),getLong(1),getString(2),getInt(3)!=0,getInt(4)!=0,getInt(5)!=0,
                if(columnCount>7) getString(7) else "",getInt(6)!=0,if(columnCount>8)getString(8) else ""))
        }
        rows
    }
    fun full(c:Context,id:Long,show:(Note)->Unit)=run(c,{
        it.notes("SELECT id,stamp,body,kept,plan,done,everPinned,raw,modelBody FROM notes WHERE id=?",id.toString()).firstOrNull()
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
            else->d.notes(PREVIEW+RECENT,limit.toString())
        }
        plans to rows
    }) { if(it!=null)show(it) }
}
