package app.douvoice.ime;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
class NoDeadlineSmoke {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static final class Mock extends HttpURLConnection {
  final ByteArrayOutputStream request=new ByteArrayOutputStream();
  Mock(URL u){super(u);last=this;}
  public void connect(){}
  public void disconnect(){}
  public boolean usingProxy(){return false;}
  public OutputStream getOutputStream(){return request;}
  public int getResponseCode(){return 200;}
  public InputStream getInputStream(){return new ByteArrayInputStream("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"请检查设置。\"}}]}".getBytes(StandardCharsets.UTF_8));}
 }
 static Mock last;
 public static void main(String[] a)throws Exception {
  URL.setURLStreamHandlerFactory(name->"https".equals(name)?new URLStreamHandler(){
   protected URLConnection openConnection(URL u){return new Mock(u);}
  }:null);
  String text=Net.polish("https://mock.example/v1/chat/completions","test-key","mock","请检查设置。","","",PolishBudget.NO_DEADLINE);
  ok(text.equals("请检查设置。")&&last.getReadTimeout()==0&&last.getConnectTimeout()>0);
  ok(!PolishDelivery.autoFill(true,VoiceJournal.Reason.POLISH_INCOMPLETE));
  ok(!PolishDelivery.autoFill(true,VoiceJournal.Reason.TIMEOUT));
  ok(!PolishDelivery.autoFill(true,VoiceJournal.Reason.POLISH_UNCHANGED_ROUGH));
  ok(!PolishDelivery.autoFill(true,VoiceJournal.Reason.POLISH_SETTINGS));
  ok(PolishDelivery.autoFill(false,VoiceJournal.Reason.POLISH_OFF));
  ok(PolishDelivery.autoFill(true,VoiceJournal.Reason.POLISH_APPLIED));
  ok(EchoChinese.INSTANCE.instruction("深度").contains("口头骂词"));
  ok(!EchoChinese.INSTANCE.instruction("深度").equals(EchoChinese.INSTANCE.instruction("极速")));
  ok(EchoChinese.INSTANCE.run("报告",true,true,List.of(),new PolishCall(null),(p,h,c)->"报告").why==VoiceJournal.Reason.POLISH_UNCHANGED);
  System.out.println("PASS unlimited dictation cleanup read wait, explicit non-paste on failed cleanup, unified modes/profanity, and short Chinese request");
 }
}
