package app.douvoice.ime;
public final class FlowCleanupSmoke {
 static void eq(String raw,String expected){
  String got=SpeechClean.fallback(raw);if(!expected.equals(got))throw new AssertionError(got+" != "+expected);
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  eq("呃，我我觉得这按钮太小了。","我觉得这按钮太小了。");
  eq("嗯，我同意。","嗯，我同意。");
  eq("哇，太好了，先看看，试一试。","哇，太好了，先看看，试一试。");
  eq("我赞成，呃，先别发。","我赞成，先别发。");
  eq("明天记得带电脑，明天记得带电脑，先别发。","明天记得带电脑，先别发。");
  eq("很重要很重要，别忘了。","很重要很重要，别忘了。");
  eq("他说「呃，看看」这几个字。","他说「呃，看看」这几个字。");
  eq("今天先把图片发给我看看确认版本对不对，另外，我还要把价格和日期都检查一遍。","今天先把图片发给我看看确认版本对不对。\n\n另外，我还要把价格和日期都检查一遍。");
  String raw="明天三点，不对，四点开会，先别发。";
  check(PolishResult.finish(raw,true,true,"",s->"明天四点开会。先别发。").text.equals("明天四点开会。先别发。"));
  check(PolishResult.finish(raw,true,true,"",s->"明天五点开会，先发。").text.equals(raw));
  check(Net.isFastFlash("deepseek-v4.1-flash")&&Net.isFastFlash("deepseek-v4.1-flash-1214")&&!Net.isFastFlash("deepseek-v4-pro"));
  System.out.println("PASS 11 Flow cleanup cases: paragraph breaks, repeat removal, expressive words, correction and Fast routing");
 }
}
