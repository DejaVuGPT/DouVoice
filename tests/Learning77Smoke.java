package app.douvoice.ime;
import java.util.*;
public class Learning77Smoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  long now=1800000000000L;
  var mem=new LearningMemory(List.of(
    new MemoryLine(10,now,"更新打印机驱动"),
    new MemoryLine(9,now-10000,"打印机接入梦枣云印"),
    new MemoryLine(8,now-20000,"下班吃饭"),
    new MemoryLine(7,now-86400000,"梦枣云印支持打印机驱动"),
    new MemoryLine(6,now-1000,"打印机驱动密码123"),
    new MemoryLine(5,now-32*86400000L,"旧打印机驱动")),now);
  var a=new LearningInput(10,"","更新打印机驱动",false,false);
  var lines=mem.related(List.of(a));
  check(lines.size()==2 && lines.get(0).getId()==9 && lines.get(1).getId()==7);
  check(!LearningRules.payload(List.of(a)).contains("梦枣"));
  var b=new LearningInput(10,"","更新打印机驱动",false,false,1,List.of("打印机接入梦枣云印","密码123"));
  String payload=LearningRules.payload(List.of(b));
  check(payload.contains("更新打印机驱动") && payload.equals(LearningRules.payload(List.of(a))));
  check(!payload.contains("context_only") && !payload.contains("梦枣") && !payload.contains("密码"));
  var name=new LearnedRule("word","","梦枣云印","","",1);
  var once=new LearningInput(11,"","本机安装梦枣云印",false,false);
  var empty=new LearningMemory(List.of(),now);
  check(empty.screen(List.of(name),List.of(once)).isEmpty());
  check(empty.screen(List.of(name),List.of(once,new LearningInput(12,"","本机安装梦枣云印。",false,false))).isEmpty());
  String raw=Learning67Smoke.candidate("correction","梦早云印","梦枣云印","打印机","",15);
  check(LearningRules.parse(raw,List.of(new LearningInput(15,"打印机接入梦早云印","打印机接入梦枣云印",true,false))).isEmpty());
  check(LearningRules.parse(raw,List.of(new LearningInput(15,"打印机接入梦早云印","打印机接入梦枣云印",true,true))).size()==1);
  check(mem.screen(List.of(name),List.of(once)).get(0).getEvidence()==3);
  check(mem.screen(List.of(name),List.of(a)).isEmpty());
  check(empty.screen(List.of(name),List.of(new LearningInput(1,"安装梦早云印","安装梦枣云印",true,true))).size()==1);
  for(String t:List.of("进一步优化","今天下午","帮我检查打印机","我觉得这个可以")){
   String response=Learning67Smoke.candidate("word","",t,"","",1);
   check(LearningRules.parse(response,List.of(new LearningInput(1,"",t,false,false))).isEmpty());
  }
  var rules=new ArrayList<LearnedRule>();
  for(int i=0;i<2000;i++)rules.add(new LearnedRule("word","","Product"+i,"","",1));
  check(LearningRules.read(LearningRules.encode(rules)).size()==2000);
  System.out.println("PASS local context ranking, no unselected snippets, evidence, filler rejection, 2000 rules");
 }
}
