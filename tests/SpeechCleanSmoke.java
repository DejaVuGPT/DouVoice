package app.douvoice.ime;
public class SpeechCleanSmoke {
 static int count;
 static void eq(String raw,String want){
  String got=SpeechClean.clean(raw);
  if(!want.equals(got)||!got.equals(SpeechClean.clean(got)))throw new AssertionError(raw+" => "+got);
  count++;
 }
 public static void main(String[] args){
  eq("我我我觉得我觉得效果不错。","我觉得效果不错。");
  eq("嗯，呃，我，我想问，我想问一下。","我想问一下。");
  eq("然后，然后就是就是有点慢。","然后就是有点慢。");
  eq("这个这个按钮，能不能，能不能挪一下？","这个按钮，能不能挪一下？");
  eq("我想说我想说明天开会。","我想说明天开会。");
  eq("我觉得，我觉得先先别发 0.1.9。","我觉得先别发 0.1.9。");
  eq("先先别发，明天 14:30 再说。","先别发，明天 14:30 再说。");
  eq("帮我把，帮我把字体调大一点。","帮我把字体调大一点。");
  eq("还有就是，还有就是，设置页也改一下。","还有就是，设置页也改一下。");
  for(String s:new String[]{"让我想想，看看效果，试一试。","好好说话，慢慢来。","很重要很重要！","不不不，别发。","妈妈说谢谢大家。","他说“我我我想说”。","然后是 2 份，再来 2 份。","先别发，先别发。","请逐字保留我觉得我觉得。","他告诉我我想错了。","0.1.9，不对，0.1.10。","我想想我想说什么。","可以可以，哈哈哈。","那个文件夹在那边。","一一核对，人人有份。","我想要这个，那个也要。","我觉得好，我觉得可以。","我想看看你刚才说的那个。","我我我",""})eq(s,s);
  System.out.println("PASS "+count+" Chinese speech cleanup and idempotence cases");
 }
}
