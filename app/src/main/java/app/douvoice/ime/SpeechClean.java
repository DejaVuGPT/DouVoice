package app.douvoice.ime;

import java.util.regex.Pattern;

/** Only collapse familiar restarts. Leave arbitrary words and sentence meaning to the editor. */
final class SpeechClean {
 private static final String PAUSE="[ \\t]*[,，、…]?[ \\t]*";
 private static final String START="(^|[，,。！？!?；;：:\\s])";
 private static final Pattern STUTTER=Pattern.compile(START+
  "([我你他她它这那就先])(?:"+PAUSE+"\\2)++(?=[想觉认希建打要们是有可会能需来把请说在去看帮给得个样种边次里别做让])");
 private static final Pattern LEAD=Pattern.compile("先(?:先)++(?=别|看|去|把|做|说|发|让|试|用|等)");
 private static final Pattern RESTART=Pattern.compile(
  "(我觉得|我认为|我的意思是|我的意思|我想说|我想问|我想要|我希望|我建议|我这边|你帮我|麻烦你|能不能|可不可以|就是说|也就是说|然后呢|然后|就是|所以|但是|因为|其实|比如说|比如|这个|那个|这边|那边|我们先|我们要|我需要|我打算|怎么说呢|还有就是|还有呢|帮我把|能帮我)"+
  "(?:"+PAUSE+"\\1)++(?=[\\p{IsHan}A-Za-z0-9，,。！？!?；;：:\\s]|$)");
 private static final Pattern HESITATION=Pattern.compile(START+"(?:(?:嗯+[，, ]+)?(?:[呃额]+[，, ]+){1,8}|嗯{2,}[，, ]+)(?=我|你|咱|我们|这个|那个|然后|就是|其实|所以|但是|请|麻烦)");
 private static final Pattern QUOTED=Pattern.compile("[“”‘’「」『』\"\\x60]|逐字|原样|照着念|重复[一两三四五0-9]次");
 // Only remove isolated inner stalling sounds; keep a leading affirmative "嗯" and expressive interjections.
 private static final Pattern INNER_FILLER=Pattern.compile("(?<=[，,；;])\\s*(?:嗯|呃|那个|就是说)(?:[、 ]*(?:嗯|呃))*[，,]+");
 private static final Pattern STALLED_LEAD=Pattern.compile("^那个(?=我我|你你|我们我们)");
 private static final Pattern FALSE_LEAD=Pattern.compile("^(?:呃[，, ]+|(?:那个|就是说)[，, ]+)(?=我|你|请|麻烦|帮我|我们)");
 private static final Pattern SAME_CLAUSE=Pattern.compile("(^|[，,。！？；;])([\\p{IsHan}]{5,26})(?:[，,]\\2)+(?=[，,。！？；;]|$)");
 private static final Pattern EMPHASIS=Pattern.compile("很|太|特别|一定|千万|必须|绝对|真的|记住|拜托|求你|再说一遍|重复|别|不");
 private static final Pattern TOPIC=Pattern.compile("([，,；;])\\s*(?=(?:另外|还有一件事|最后一件事|第二点|第三点)(?=[，,：:]|[我要是这那]))");
 static String fallback(String raw){
  String text=clean(raw);
  if(text.length()>12000||QUOTED.matcher(text).find())return text;
  String candidate=FALSE_LEAD.matcher(text).replaceFirst("");
  candidate=INNER_FILLER.matcher(candidate).replaceAll("");
  java.util.regex.Matcher m=SAME_CLAUSE.matcher(candidate);
  StringBuffer b=new StringBuffer();
  while(m.find())if(!EMPHASIS.matcher(m.group(2)).find())m.appendReplacement(b,java.util.regex.Matcher.quoteReplacement(m.group(1)+m.group(2)));
  m.appendTail(b);candidate=b.toString();
  if(candidate.length()>=25)candidate=TOPIC.matcher(candidate).replaceAll(java.util.regex.Matcher.quoteReplacement("。\n\n"));
  return candidate.isEmpty()||!DraftGuard.preserves(raw,candidate)?text:candidate;
 }
 // Exact standalone replies only. Questions, names, corrections and numbers still use the editor.
 private static final Pattern READY=Pattern.compile("(?:好|好的|好啊|好吧|没问题|可以|可以了|收到|收到了|知道了|明白了|谢谢|谢谢你|辛苦了|不客气|不用谢|没关系|早安|晚安|明天见|再见|马上到|我到了|稍等一下)[。！!]?");
 static boolean ready(String raw,String vocab){
  return raw.length()<=6&&READY.matcher(raw).matches()&&vocab.trim().isEmpty();
 }
 static String clean(String raw){
  if(raw.length()>12000||QUOTED.matcher(raw).find())return raw;
  String out=STALLED_LEAD.matcher(raw).replaceFirst("");
  for(int i=0;i<2;i++){
   String prev=out;
   out=HESITATION.matcher(out).replaceAll("$1");
   out=STUTTER.matcher(out).replaceAll("$1$2");
   out=LEAD.matcher(out).replaceAll("先");
   out=RESTART.matcher(out).replaceAll("$1");
   if(out.equals(prev))break;
  }
  return out.equals(raw)||out.isEmpty()||!DraftGuard.preserves(raw,out)?raw:out;
 }
}
