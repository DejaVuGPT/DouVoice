package app.douvoice.ime;

public final class ConversationalPolishSmoke {
 private static int count;
 private static void expect(String expected,String actual){
  if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);
  count++;
 }
 private static void guard(boolean expected,String original,String edited){
  if(DraftGuard.preserves(original,edited)!=expected)throw new AssertionError(expected+": "+original+" / "+edited);
  count++;
 }
 public static void main(String[] args){
  expect("我觉得按钮有点小。",SpeechClean.fallback("那个我我觉得按钮有点小。"));
  expect("嗯，我同意。",SpeechClean.fallback("嗯，我同意。"));
  expect("哇，先看看，试一试，好好讲。",SpeechClean.fallback("哇，先看看，试一试，好好讲。"));
  expect("很重要很重要！",SpeechClean.fallback("很重要很重要！"));
  expect("记住把门关好，记住把门关好。",SpeechClean.fallback("记住把门关好，记住把门关好。"));
  expect("先别部署，先别部署。",SpeechClean.fallback("先别部署，先别部署。"));
  expect("这个视频，先不发。",SpeechClean.fallback("这个视频，呃，先不发。"));
  expect("明天记得带电脑，等我确认。",SpeechClean.fallback("明天记得带电脑，明天记得带电脑，等我确认。"));
  expect("事情先按原来的办法处理，直接告诉负责的同事。\n\n另外，我想再确认一下文件名。",SpeechClean.fallback("事情先按原来的办法处理，直接告诉负责的同事，另外，我想再确认一下文件名。"));
  expect("打开设置页这段别修改，我会自己再试一次。",SpeechClean.fallback("打开设置页这段别修改，我会自己再试一次。"));
  expect("千问语音输入",SpeechPunctuation.forInput("千问语音输入。",false));
  expect("DeepSeek V4.1",SpeechPunctuation.forInput("DeepSeek V4.1.",false));
  expect("能不能先等等？",SpeechPunctuation.forInput("能不能先等等？",false));
  expect("我觉得可以先等等。",SpeechPunctuation.forInput("我觉得可以先等等",false));
  guard(true,"下午三点，不对，四点开会。","下午四点开会。");
  guard(true,"下午三点，不对，四点，不对，五点。","下午五点。");
  guard(false,"不是三份，而是四份。","四份。");
  guard(true,"不是 0.5.63，而是 0.5.64。","不是0.5.63，而是0.5.64。");
  guard(false,"他说“先做 3 份，不对，4 份”。","他说“先做 4 份”。");
  guard(false,"别部署也别发布。","别部署。");
  guard(false,"别上传，先保存。","先上传，不要保存。");
  guard(false,"不要打开。","可以不打开。");
  guard(false,"暂不发送。","禁止发送。");
  guard(true,"别上传。","请勿上传。");
  guard(false,"微信别发，QQ 可以发。","微信可以发，QQ 别发。");
  guard(true,"企业微信别发，QQ 可以发。","别发到企业微信，QQ 可以发。");
  guard(true,"最多5份，至少3份。","不超过5份，不少于3份。");
  guard(false,"五份以内。","五份以上。");
  guard(false,"最多 5 份。","至少 5 份。");
  guard(false,"最多 5 份，3 张备用。","先要 5 份，最多 3 张备用。");
  guard(false,"仅限一个人。","一个人。");
  guard(false,"等我确认之后再发布。","等我确认之前再发布。");
  guard(false,"196×196 mm，单价 25 元，0.1.43。","169×196 mm，单价 25 元，0.1.43。");
  String spoken="我想先打 3 份练习题，最多打 5 份。不要改名字，也别上传。剩下的明天我自己看，先不要发。";
  expect(spoken,PolishResult.finish(spoken,true,true,"",s->"我想打 3 份练习题，最多打 5 份。不改名字。剩下的明天我再看。").text);
  expect("我想先打 3 份练习题，最多 5 份。不要改名字，别上传。剩下的明天我自己看，先不要发。",
   PolishResult.finish(spoken,true,true,"",s->"我想先打 3 份练习题，最多 5 份。不要改名字，别上传。剩下的明天我自己看，先不要发。").text);
  System.out.println("PASS "+count+" shared synthetic conversational Chinese and draft-safety cases");
 }
}
