package app.douvoice.ime;

import java.util.regex.Pattern;

final class SpeechPunctuation {
 // A deliberate ellipsis, a question/exclamation or quoted text is preserved.
 private static final Pattern FINAL_DOT=Pattern.compile("(?<![。.]|…)[。.]$");
 private static final Pattern INNER_STOP=Pattern.compile("\\.(?=\\s+[A-Z])|[。!?！？]");
 private static final Pattern SPACES=Pattern.compile("[\\s，,、]+");
 private static final Pattern SUBJECT=Pattern.compile("(?:我(?:们)?|你(?:们)?|您|他(?:们)?|她(?:们)?|它|这件事|这个(?:功能|版本|按钮)?|那件事)(?:已经|觉得|认为|打算|希望|建议|能不能|可不可以|必须|需要|想|要|会|想要|不能|不想|不是|正在|在|是|有|没有|没|到了|来了|走了|知道|可以|应该|不会|不需要|不行|准备|喜欢|解决|先|就|很|挺|别|发|给|试|说|去)(?=.)|^(?:我|你|他|她)(?:到了|来了|走了|知道了)$");
 private static final Pattern INSTRUCTION=Pattern.compile("^(?:请(?:你|您)?|麻烦|帮我|你帮我|不要|先别|先把|记得|明天记得|可不可以|能不能).{1,}");
 private static final Pattern ENGLISH=Pattern.compile("(?i)^(?:i|we|you|he|she|they|it|this|that)\\s+(?:am|is|are|have|has|had|can|could|will|would|do|did|don't|want|need|think|like|works|worked|looks|look)\\b");
 private static final Pattern PROSE=Pattern.compile("(?:因为.{1,}所以|如果.{1,}就|虽然.{1,}但是|不仅.{1,}而且|(?:已经|正在|需要|请|建议).{2,}(?:了|一下|出来|完成)|(?:可以|无法|已经|还没|尚未)(?:打开|保存|连接|运行|完成|发送|识别|修复))");
 static String withoutDot(String s){return FINAL_DOT.matcher(s).replaceFirst("");}
 static String forInput(String text,boolean search){
  if(text==null||text.isEmpty())return text;
  String value=text.trim();
  if(value.endsWith("…")||value.endsWith("...")||value.endsWith("。。")||value.matches("(?s).*[！？!?，,；;：:“”「」『』\"]$"))return text;
  String core=withoutDot(value);
  if(core.isEmpty())return text;
  // A newline is layout, not proof that a final label or list item is a sentence.
  int lineBreak=value.lastIndexOf('\n');
  if(lineBreak>=0){
   int start=lineBreak+1;
   while(start<value.length()&&(value.charAt(start)==' '||value.charAt(start)=='\t'))start++;
   return value.substring(0,start)+forInput(value.substring(start),search);
  }
  if(INNER_STOP.matcher(core).find())
   return core.equals(value)?value+(hasHan(value)?"。":"."):text;
  if(search)return core;
  boolean sentence=SUBJECT.matcher(core).find()||INSTRUCTION.matcher(core).find()||ENGLISH.matcher(core).find()||PROSE.matcher(core).find();
  if(sentence)return core.equals(value)?value+(hasHan(value)?"。":"."):text;
  String compact=SPACES.matcher(core).replaceAll("");
  if(hasHan(core)?compact.length()<=12:SPACES.split(core).length<=5)return core;
  return text; // Ambiguous longer text: preserve punctuation from the recognizer/editor.
 }
 static boolean hasHan(String s){return s.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN);}
}
