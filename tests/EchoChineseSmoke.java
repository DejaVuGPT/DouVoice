package app.douvoice.ime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class EchoChineseSmoke {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] a){
  EchoChinese route=EchoChinese.INSTANCE;
  String original="我我想先试一下，那个可以看看";
  check(route.applies(original)&&!route.applies("Try again"));
  AtomicInteger calls=new AtomicInteger();
  check(route.run("报告",true,true,List.of(),new PolishCall(null),(p,h,c)->{check(p.getText().equals("报告"));return "报告";}).text.equals("报告"));
  check(route.run(original,true,true,List.of(),new PolishCall(null),(p,h,c)->{
    check(p.getText().equals(original)); calls.incrementAndGet();return "我想先试一下，可以看看。";
  }).why==VoiceJournal.Reason.POLISH_APPLIED && calls.get()==1);
  check(route.run(original,true,true,List.of(),new PolishCall(null),(p,h,c)->{throw new Net.IncompletePolish();}).text.equals(original));
  String history="先把那个上周汇报收到的客户反馈全部做成一个可编辑的问题清单";
  calls.set(0);
  check(route.run("今天再看看文档",true,true,List.of(history),new PolishCall(null),(p,h,c)->{
    int n=calls.getAndIncrement();
    check(n==0?!h.isEmpty():h.isEmpty()); return n==0?history+"，今天再看看文档。":"今天再看看文档。";
  }).text.equals("今天再看看文档。") && calls.get()==2);
  check(route.forInput("豆豆语音。",false).equals("豆豆语音"));
  EchoRecent mem=new EchoRecent();
  mem.remember("window:session",2,history);
  check(mem.read("window:session",3).size()==1);
  check(mem.read("new:session",4).isEmpty());
  mem.remember("new:session",5,history);
  check(mem.read("new:session",180006).isEmpty());
  String longText="先准备报告，再回到具体测试步骤。".repeat(160);
  StringBuilder source=new StringBuilder();
  for(EchoChinese.Part p:route.parts(longText)) source.append(p.getText());
  check(route.parts(longText).size()>1 && source.toString().equals(longText));
  check(route.parts("看看。".repeat(300)).size()==1);
  check(route.run(longText,true,true,List.of(history),new PolishCall(null),(p,h,c)->{
    check(h.isEmpty());return p.getText();
  }).why==VoiceJournal.Reason.POLISH_APPLIED);
  check(route.separator("1. 第一项","2. 第二项",false).equals("\n"));
  check(route.separator("正文","2. 第二项",false).equals("\n\n"));
  check(route.separator("接口 API,","OpenCode Go",true).equals(" "));
  check(route.separator("先备","份再更新",true).isEmpty());
  String fragment=("这一大段并没有句号，后半句要继续保留。").repeat(160)+ "保留尾巴";
  var pieces=route.parts(fragment);
  check(pieces.size()>1 && pieces.get(pieces.size()-1).getText().length()>=120);
  check(pieces.get(1).getPrior().length()<=130);
  String noStops="汉".repeat(2200);
  var hard=route.parts(noStops);
  check(hard.size()>1&&hard.get(0).getTrailingMid()&&hard.get(1).getLeadingMid());
  System.out.println("PASS Echo Chinese raw input, short bypass, scoped TTL, leak retry, raw fallback, complete chunk routing and punctuation");
 }
}
