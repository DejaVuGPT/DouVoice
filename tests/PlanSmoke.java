package app.douvoice.ime;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
class PlanSmoke{
 static void ok(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String a="明天下午我们一起去开会，记得把合同也带上。",b="另外财务那边还需要一份发票。";
  AtomicInteger n=new AtomicInteger();
  try(PolishPlan p=new PolishPlan(t->{n.incrementAndGet();return t;})){
   p.preview(a);p.preview(a+b);ok(p.finish(a).equals(a));ok(n.get()==1);
  }
  try(PolishPlan p=new PolishPlan(t->t.equals(a)?"已作废。":t)){
   p.preview(a);ok(p.finish(a+"不对，改成周五。").equals(a+"不对，改成周五。"));
  }
  CountDownLatch both=new CountDownLatch(2);
  try(PolishPlan p=new PolishPlan(t->{both.countDown();ok(both.await(2,TimeUnit.SECONDS));return t;})){
   p.preview(a);ok(p.finish(a+b).equals(a+b));
  }
  AtomicInteger transportCalls=new AtomicInteger();
  try(PolishPlan p=new PolishPlan(t->{transportCalls.incrementAndGet();throw new java.net.SocketTimeoutException();})){
   p.preview(a);
   try{p.finish(a);throw new AssertionError("Expected transport error");}
   catch(java.net.SocketTimeoutException expected){ok(transportCalls.get()==1);}
  }
  ok(PolishPlan.split((a+b).repeat(5))<0);
  String longer=a.repeat(4)+b.repeat(6);
  ok(PolishPlan.split(longer)>0&&PolishPlan.split(longer+"不是这样的")<0);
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
  System.out.println("PASS speculation reuse, revision, parallel join, long text, scene and amount guards");
 }
}
