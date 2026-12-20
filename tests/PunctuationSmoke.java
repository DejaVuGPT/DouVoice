package app.douvoice.ime;
public final class PunctuationSmoke {
 static void check(String input,boolean search,String expected){
  String out=SpeechPunctuation.forInput(input,search);if(!out.equals(expected))throw new AssertionError(input+" => "+out+" != "+expected);
 }
 public static void main(String[] args){
  check("开发板。",false,"开发板");check("豆豆语音 设置。",false,"豆豆语音 设置");check("DeepSeek API.",false,"DeepSeek API");
  check("Codex 0.1.15。",false,"Codex 0.1.15");check("版本 1.2.3.",false,"版本 1.2.3");check("谢谢。",false,"谢谢");
  check("我到了。",false,"我到了。");check("我到了",false,"我到了。");check("先别发",false,"先别发。");
  check("帮我改一下",false,"帮我改一下。");check("我觉得这个这个按钮可以再往左移一点。",false,"我觉得这个这个按钮可以再往左移一点。");
  check("我到了。你开始吧。",false,"我到了。你开始吧。");check("我到了。你开始吧",false,"我到了。你开始吧。");
  check("我觉得可以。",true,"我觉得可以");check("真的吗？",false,"真的吗？");check("太棒了！",false,"太棒了！");
  check("好的…",false,"好的…");check("等等...",false,"等等...");check("他说“你好”。",false,"他说“你好”。");check("We need a fix",false,"We need a fix.");
  check("api.deepseek.com.",false,"api.deepseek.com");check("文件 report.pdf。",false,"文件 report.pdf");
  check("模型配置\n  DeepSeek API",false,"模型配置\n  DeepSeek API");
  check("清单\n- U 盘。",false,"清单\n- U 盘");
  check("设置\n请先关闭代理",false,"设置\n请先关闭代理。");
  check("设置\n可以吗？",false,"设置\n可以吗？");
  System.out.println("PASS 26 punctuation cases: fragments, draft sentences, versions, search, expressive punctuation");
 }
}
