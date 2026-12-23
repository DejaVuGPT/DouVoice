package app.douvoice.ime;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
public class Release62Smoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static String stream(String s)throws Exception {
  return Net.readSse(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)){
   @Override public synchronized int read(byte[] b,int offset,int len){return super.read(b,offset,Math.min(len,2));}
  },null);
 }
 public static void main(String[] args)throws Exception {
  String event="data: {\"choices\":[{\"delta\":{\"content\":\"你好😊\"}}]}";
  String end="data: {\"choices\":[{\"finish_reason\":\"stop\",\"delta\":{\"content\":\"！\"}}]}";
  check(stream(event+"\r\n\r\n"+end).equals("你好😊！"));
  check(stream(event+"\ndata: [DONE]").equals("你好😊"));
  check(stream("data: {\"choices\":[{\"message\":{\"content\":\"整段\"}}]}").equals("整段"));
  for(String broken:new String[]{event,event+"\n",event+"\r\n: keep-alive\n"}){
   try{stream(broken);throw new AssertionError();}catch(Net.IncompletePolish expected){}
  }
  try{Net.readSse(new ByteArrayInputStream(new byte[2200000]),null);throw new AssertionError();}catch(IOException expected){}
  try{stream("data: {\"error\":{\"message\":\"NEVER_SHOW_PRIVATE_TEXT\"}}\n");throw new AssertionError();}
  catch(EchoPolishError.ServiceError e){check(!e.getMessage().contains("NEVER_SHOW"));}
  var c=new SessionConfig(Map.of("clean",true,"url","https://example.org/v1/chat/completions","key","demo","model","m","vocab","中文\nTerm"));
  check(c.getConfigured() && c.needsModel("今天开会",false) && !c.needsModel("你好",false) && c.needsModel("好",true));
  String journal="";
  for(int i=0;i<5000;i++) journal=VoiceJournal.append(""+i,journal);
  String[] entries=journal.split("\n");check(entries.length==1000&&entries[999].equals("4000"));
  check(!VoiceJournal.report("0\t8888\t悬浮球\tINSERT\tWRITE_EMPTY\t0\tbad","x").contains("8888"));
  System.out.println("PASS split UTF-8, final delta, stream EOF, bounded event, upstream redaction, model gating, journal rollover");
 }
}
