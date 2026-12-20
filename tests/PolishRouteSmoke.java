package app.douvoice.ime;
public final class PolishRouteSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  String a="我觉得界面挺好的。",b="我觉得界面挺好的，可不可以把按钮再大一点？";
  int[] calls={0};
  PolishResult full=PolishResult.finish(a+b,true,true,"",t->{calls[0]++;check(t.contains(a)&&t.contains(b));return "我觉得界面挺好的，可不可以把按钮再大一点？";});
  check(calls[0]==1&&full.status.equals("AI 润色完成")&&full.why==VoiceJournal.Reason.POLISH_APPLIED);
  PolishResult unchanged=PolishResult.finish(b,true,true,"",t->t);check(unchanged.status.equals("AI 检查无须修改")&&unchanged.why==VoiceJournal.Reason.POLISH_UNCHANGED);
  check(PolishResult.finish("收到。",true,true,"",t->{throw new AssertionError();}).status.contains("常用短句"));
  check(PolishResult.finish(b,false,true,"",t->{throw new AssertionError();}).text.equals(b));
  check(PolishResult.finish(b,true,false,"",t->{throw new AssertionError();}).status.contains("配置不完整"));
  check(PolishResult.finish(b,true,true,"",t->{throw new Net.HttpError(401);}).status.contains("HTTP 401"));
  PolishResult guarded=PolishResult.finish("预算300元，先别发。",true,true,"",t->"预算500元，发出去。");
  check(guarded.text.contains("300")&&guarded.text.contains("别发")&&guarded.status.contains("校验"));
  check(PolishResult.finish(b,true,true,"",t->{throw new java.net.SocketTimeoutException();}).status.contains("超时"));
  System.out.println("PASS full transcript route, unchanged, local, disabled, missing config, auth, number guard, timeout");
 }
}
