package app.douvoice.ime;

public final class WeChatImeRouteSmoke {
 static void check(boolean value){if(!value)throw new AssertionError();}

 public static void main(String[] args){
  String wechat="com.tencent.mm", longer="字".repeat(80);
  check(BubbleRules.prioritizeLongWeChatIme(wechat,longer,true,true,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,"字".repeat(79),true,true,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,"😀".repeat(40),true,true,true,true));
  check(BubbleRules.prioritizeLongWeChatIme(wechat,"😀".repeat(80),true,true,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,longer,false,true,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,longer,true,false,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,longer,true,true,false,true));
  check(!BubbleRules.prioritizeLongWeChatIme(wechat,longer,true,true,true,false));
  check(!BubbleRules.prioritizeLongWeChatIme("com.tencent.wework",longer,true,true,true,true));
  check(!BubbleRules.prioritizeLongWeChatIme(null,longer,true,true,true,true));
  System.out.println("PASS long WeChat same-session IME route and legacy fallback");
 }
}
