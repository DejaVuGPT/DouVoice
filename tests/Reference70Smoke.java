package app.douvoice.ime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
public class Reference70Smoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static String system(JSONObject b){return b.getJSONArray("messages").getJSONObject(0).getString("content");}
 static String user(JSONObject b){return b.getJSONArray("messages").getJSONObject(1).getString("content");}
 public static void main(String[]args)throws Exception{
  var v=Vocab.parse("AlphaBot\nBetaSearch\nGammaCloud\nDeltaCode\nEchoTools\nAIPanel\nProject Nova\nNova Bot -> NovaBot");
  String raw="AlphaBot runs recurring jobs. The other tool handles personal work.";
  String mixed="AlphaBot负责定时任务，另一个工具处理个人工作。";
  String invented="AlphaBot, BetaSearch, GammaCloud, DeltaCode, EchoTools, AIPanel, and Project Nova run recurring jobs.";
  var scoped=v.scoped(raw,null);
  check(scoped.getTerms().equals(List.of("AlphaBot")));check(scoped.getMappings().isEmpty());
  check(ReferenceGuard.anchored("I use Nova Bot","NovaBot"));check(!ReferenceGuard.anchored("AlphaBot123","AlphaBot"));
  check(v.scoped("Nova Bot is a useful tool.",null).getMappings().size()==1);
  check(new ReferenceGuard(raw,v,null,null,null).suspect(invented));
  check(new ReferenceGuard(mixed,v,null,null,null).suspect(invented));
  check(new ReferenceGuard("我今天在谈两个工具",new Vocab(),null,null,null).suspect("BetaSearch, GammaCloud, DeltaCode, EchoTools, and AIPanel are tools."));
  check(!new ReferenceGuard(raw,v,null,null,null).suspect(raw));
  check(!new ReferenceGuard("AlphaBot, GammaCloud, DeltaCode, EchoTools are tools.",v,null,null,null).suspect("AlphaBot, GammaCloud, DeltaCode, EchoTools are tools."));
  check(!new ReferenceGuard("Nova Bot is a useful tool.",v,null,null,null).suspect("NovaBot is a useful tool."));
  check(!new ReferenceGuard("今天讨论几种交通方式：汽车、飞机、火车、轮船。",new Vocab(),null,null,null).suspect("Today we discussed cars, airplanes, trains, and ships."));
  var st=new EchoPolisher.Settings("m",v,null,"default",OutputMode.TRANSLATE_TO_ENGLISH);
  AtomicInteger calls=new AtomicInteger();
  var result=EchoPolisher.polish(mixed,"GammaCloud",null,st,new PolishCall(null),(b,c)->{
    if(calls.incrementAndGet()==1){
      check(system(b).contains("AlphaBot")&&!system(b).contains("BetaSearch")&&!user(b).contains("GammaCloud"));
      return invented;
    }
    check(!system(b).contains("AlphaBot")&&!system(b).contains("BetaSearch")&&!user(b).contains("GammaCloud"));
    return raw;
  });
  check(calls.get()==2&&result.text.equals(raw));
  try{EchoPolisher.polish(mixed,null,null,st,new PolishCall(null),(b,c)->invented);throw new AssertionError("repeated unsupported result accepted");}
  catch(EchoPolishError.UnutteredTerms expected){}
  var out=EchoPolish.translate(mixed,true,true,null,st,new PolishCall(null),(b,c)->invented);
  check(!out.fill&&out.recovery.equals(mixed)&&out.why==VoiceJournal.Reason.UNUTTERED_TERMS);
  var corrected=new LearnedRule("word","","GammaCloud","","",2,true,false);
  var prefs=new HashMap<String,Object>(Map.of("asr",Echo.URL,"vocab","AlphaBot","learningRules067",LearningRules.encode(List.of(corrected))));
  check(new SessionConfig(prefs).asrHotwords().isEmpty());
  prefs.put("asrManualHotwords070",true);
  check(new SessionConfig(prefs).asrHotwords().equals("AlphaBot"));
  check(new SessionConfig(prefs).asrHotwords("https://example.invalid/v1/audio/transcriptions").isEmpty());
  System.out.println("PASS per-chunk glossary scope, no app name, unsupported list detection, clean retry, no-fill on repeat, default no ASR corpus and manual-only opt-in");
 }
}
