package app.douvoice.ime;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
class PlanSmoke{
 static void ok(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String a="明天下午我们一起去开会，记得把合同也带上。",b="另外财务那边还需要一份发票。";
  AtomicInteger n=new AtomicInteger();
  String finalText=a.repeat(6)+b+"不对，改成周五。";
  try(PolishPlan p=new PolishPlan(t->{n.incrementAndGet();ok(t.equals(finalText));return t;})){
   ok(p.finish(finalText).equals(finalText));
   try{p.finish(finalText);throw new AssertionError();}catch(CancellationException expected){}
   ok(n.get()==1);
  }
  PolishPlan cancelled=new PolishPlan(t->{throw new AssertionError("A closed draft must not send");});
  cancelled.close();
  try{cancelled.finish(finalText);throw new AssertionError();}catch(CancellationException expected){}
  AtomicInteger transit=new AtomicInteger();
  try(PolishPlan p=new PolishPlan(t->{transit.incrementAndGet();throw new java.net.SocketTimeoutException();})){
   try{p.finish(a);throw new AssertionError();}catch(java.net.SocketTimeoutException expected){}
   ok(transit.get()==1);
  }
  ok(PolishPlan.style("com.tencent.mm",false).contains("聊天"));
  ok(PolishPlan.style(null,true).contains("搜索"));
  try(PolishPlan p=new PolishPlan(t->"费用 500 元")){
   try{p.finish("费用 300 元");throw new AssertionError();}catch(Net.ChangedNumber expected){}
  }
  String raw="下午三点开会，预算两百元，先别发。";
  ok(DraftGuard.restore(raw,"下午3点开会，预算200元，先别发。").equals(raw));
  ok(!DraftGuard.preserves(raw,DraftGuard.restore(raw,"下午4点开会，预算200元，先别发。")));
  ok(!DraftGuard.preserves(raw,DraftGuard.restore(raw,"下午3点开会，预算200元，发出去。")));
  ok(!DraftGuard.preserves(raw,DraftGuard.restore(raw,"下午03点开会，预算200元，先别发。")));
  FamiliarTerms.learn("我要用 Codex");FamiliarTerms.learn("codex 和豆豆");
  ok(FamiliarTerms.suggest("codex","").equals("Codex"));
  ok(FamiliarTerms.suggest("别的内容","").isEmpty());
  System.out.println("PASS one final full transcript, no repeat request, cancellation, scene and amount guards");
 }
}
