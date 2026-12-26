package app.douvoice.ime

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale

/** Portable local file. The checksum detects truncation, not who created a file. */
internal data class SavedMemo(val time:Long,val text:String,val raw:String,val draft:String,
    val plan:Boolean,val done:Boolean,val priority:Long,val pinned:Boolean)
internal data class MemoArchive(val notes:List<SavedMemo>,val vocab:String,
    val manual:List<TermCorrections.Entry>,val learned:List<LearnedRule>) {
    val words get()=vocab.lineSequence().count{it.isNotBlank()}+manual.size+learned.size
    fun bytes():ByteArray {
        val rows=JSONArray()
        for(n in notes)rows.put(JSONArray().put(n.time).put(n.text).put(n.raw).put(n.draft)
            .put(n.plan).put(n.done).put(n.priority).put(n.pinned))
        val data=JSONObject().put("format","DouVoice/1").put("notes",rows).put("vocab",vocab)
            .put("manual",JSONArray(TermCorrections.encode(manual)))
            .put("learned",JSONArray(LearningRules.encode(learned))).toString().toByteArray()
        require(data.size<=LIMIT)
        return digest(data)+data
    }
    fun mergeWords(current:MemoArchive):MemoArchive {
        val entries=current.manual.toMutableList()
        for(e in manual)if(!TermCorrections.duplicate(entries,e,-1))entries.add(e)
        val rules=current.learned.toMutableList()
        val keys=rules.map{it.key}.toMutableSet()
        for(r in learned)if(keys.add(r.key) && !(r.kind=="correction" && rules.any{
            it.kind=="correction" && it.wrong.equals(r.wrong,true) && it.cue.equals(r.cue,true)
        }))rules.add(r)
        require(entries.size<=TermCorrections.LIMIT && rules.size<=LearningRules.RULE_LIMIT)
        val seen=current.vocab.lineSequence().map{it.trim().lowercase(Locale.ROOT)}.toMutableSet()
        val extra=vocab.lines().filter{it.isNotBlank() && seen.add(it.trim().lowercase(Locale.ROOT))}
        val merged=if(current.vocab.isBlank())vocab else (listOf(current.vocab)+extra).joinToString("\n")
        return MemoArchive(emptyList(),merged,entries,rules)
    }
    companion object {
        const val LIMIT=16*1024*1024
        fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
        fun read(input:InputStream):MemoArchive{
            val out=ByteArrayOutputStream()
            val buf=ByteArray(16384)
            while(true){
                val n=input.read(buf)
                if(n<0)break
                require(out.size()+n<=LIMIT+32)
                out.write(buf,0,n)
            }
            val bytes=out.toByteArray()
            require(bytes.size>32)
            val data=bytes.copyOfRange(32,bytes.size)
            require(MessageDigest.isEqual(digest(data),bytes.copyOf(32)))
            val o=JSONObject(data.toString(Charsets.UTF_8))
            require(o.getString("format")=="DouVoice/1")
            val rows=o.getJSONArray("notes")
            val notes=ArrayList<SavedMemo>()
            for(i in 0 until rows.length()){
                val n=rows.getJSONArray(i)
                val note=SavedMemo(n.getLong(0),n.getString(1),n.getString(2),n.getString(3),
                    n.getBoolean(4),n.getBoolean(5),n.getLong(6),n.getBoolean(7))
                require(note.time>0 && note.text.isNotBlank() && note.priority in 0 until Long.MAX_VALUE)
                notes.add(note)
            }
            val manual=o.getJSONArray("manual")
            val learned=o.getJSONArray("learned")
            val archive=MemoArchive(notes,o.getString("vocab"),TermCorrections.read(manual.toString()),LearningRules.read(learned.toString()))
            require(archive.manual.size==manual.length() && archive.learned.size==learned.length())
            return archive
        }
    }
}
