package app.douvoice.ime;
import java.io.*;
import java.util.*;
public class Archive79Smoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static MemoArchive read(byte[] b){return MemoArchive.Companion.read(new ByteArrayInputStream(b));}
 public static void main(String[] args){
   var n=new SavedMemo(123L,"备忘 🌱","原话","初稿",true,true,4L,false);
   var w=new LearnedRule("word","","Cloudflare","","",2);
   var e=new TermCorrections.Entry("梦早云印","梦枣云印","打印机");
   var x=new MemoArchive(List.of(n),"DouVoice\nAlpha",List.of(e),List.of(w));
   var bytes=x.bytes();
   var y=read(bytes);
   check(y.getNotes().equals(x.getNotes()) && y.getWords()==4);
   check(y.mergeWords(x).getWords()==4);
   var current=new MemoArchive(List.of(),"Alpha\nBeta",List.of(new TermCorrections.Entry("梦早云印","另一词条","打印机")),List.of());
   var merged=x.mergeWords(current);
   check(merged.getWords()==5 && merged.getManual().get(0).right.equals("另一词条"));
   bytes[bytes.length-2]^=1;
   for(var b:List.of(bytes,Arrays.copyOf(bytes,20),Arrays.copyOf(bytes,bytes.length-3))){
     try{read(b);throw new AssertionError();}catch(IllegalArgumentException expected){}
   }
   System.out.println("PASS portable archive round trip, conflict policy, truncation, corruption");
 }
}
