package app.douvoice.ime;
import java.util.*;
public final class Preview61Smoke {
 static void test(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  test(Translate.previewMillis(false,false,false)==4000);
  test(Translate.previewMillis(false,false,true)==0);
  test(Translate.previewMillis(false,true,false)==0);
  test(Translate.previewMillis(true,false,false)==0);
  test(Translate.previewMillis(true,true,true)==0);
  test(Translate.rate(0)==.7f&&Translate.rate(100)==1f&&Translate.rate(180)==1.4f);
  SessionConfig upgraded=new SessionConfig(Map.of("speakEnglishAfterInsert",false,"clean",true,"model","configured"));
  test(upgraded.getBoolean(Translate.READ,true));
  test(upgraded.getString("model","").equals("configured"));
  test(!new SessionConfig(Map.of(Translate.READ,false)).getBoolean(Translate.READ,true));
  EchoPolisher.Settings s=new EchoPolisher.Settings("demo",Vocab.parse(""),null,"default",OutputMode.TRANSLATE_TO_ENGLISH);
  PolishResult ok=EchoPolish.translate("你好",true,true,null,s,new PolishCall(null),(b,c)->"Hello.");
  test(ok.text.equals("Hello.") && Translate.shouldRead(true,ok.translate,ok.fill));
  PolishResult failed=EchoPolish.translate("你好",true,true,null,s,new PolishCall(null),(b,c)->{throw new java.io.IOException();});
  test(!Translate.shouldRead(true,failed.translate,failed.fill));
  test(!Translate.shouldRead(true,false,true));
  System.out.println("PASS Chinese preview 4s, expansion/recovery, bilingual retention, rate, upgrade default, silent errors, English success before insertion");
 }
}
