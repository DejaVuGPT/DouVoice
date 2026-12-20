package app.douvoice.ime;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DraftGuard {
 private static final String SEP="[-./:：]";
 private static final String UNITS="个百分点|万元|亿元|美元|元|块钱|人民币|小时|分钟|秒|公斤|千克|毫克|厘米|毫米|公分|公里|千米|米|mm|cm|km|年|月|日|号|点|分|页|张|份|件|个|台|天|周|岁|GB|MB|TB|Hz|kHz|MHz|GHz|%|℃";
 private static final String NUMBER="(?:[vV][ ]*)?(?:[+−-][ ]*)?[0-9]+(?:[ ]*"+SEP+"[ ]*[0-9]+)*(?:[ ]*(?:"+UNITS+"))?";
 private static final String HAN="[零〇一二两三四五六七八九十百千万亿]+(?:点[零〇一二两三四五六七八九]+)?[ ]*(?:"+UNITS+")";
 private static final Pattern TOKEN=Pattern.compile("(?:[¥$€￥][ ]*)?(?:"+NUMBER+"|"+HAN+")", Pattern.CASE_INSENSITIVE);
 private static final String NUM_CHUNK="(?:"+NUMBER+"|"+HAN+")";
 private static final Pattern CORRECTION=Pattern.compile("("+NUM_CHUNK+")\\s*[,，。;；、]?\\s*(?:(?:啊|呃|嗯|那个)[,，。 ]*)?(?:不对|说错了|我说错了|改成)\\s*[,，。;；、]?\\s*(?:应该是|是|改成)?\\s*(?="+NUM_CHUNK+")",Pattern.CASE_INSENSITIVE);
 private static final Pattern QUOTE=Pattern.compile("“[^”]*”|‘[^’]*’|「[^」]*」|『[^』]*』|\"[^\"]*\"|\\x60[^\\x60]*\\x60");
 private static final Pattern NEG=Pattern.compile("(先别|不要|(?<!能)不能|不许|禁止|暂不|先不|不得|请勿|千万别|(?<![特分识辨区差告离送性类个鉴判甄级组另])别(?!人|的|处|名|称|字)|不(?=发|上传|导出|删除|覆盖|保存|部署|运行|打印|发送|发布|修改|更改|连接|公开|分享|提交|安装|更新|重启|关闭|打开|换|用)|不是(?!很|太|特别))(?!超过|大于|小于|少于|多于|低于|高于)[ \\t]*(?:(?:先|再|去)[ \\t]*)?(上传|导出|删除|覆盖|保存|部署|运行|打印|发送|发布|修改|更改|连接|公开|分享|提交|安装|更新|重启|关闭|打开|发|改|换|用)?");
 private static final String CHANNEL="企业微信|微信|QQ|Telegram|钉钉|飞书";
 private static final Pattern TARGET=Pattern.compile(CHANNEL,Pattern.CASE_INSENSITIVE);
 private static final Pattern SUFFIX_TARGET=Pattern.compile("[ \\t]*(?:(?:到|至|给|在)[ \\t]*)?(?:"+CHANNEL+")(?:[ \\t]*(?:和|及|或|或者|、)[ \\t]*(?:"+CHANNEL+"))*",Pattern.CASE_INSENSITIVE);
 private static final Pattern SCOPE=Pattern.compile("不超过|不得超过|不能超过|不能大于|最多|至多|不多于|不小于|不低于|不少于|至少|最少|超过|大于|高于|小于|少于|低于|仅限|只限|只允许|仅允许|只在|仅在|仅当|只有|除非|否则|之前|以后|之后|以内|之内|以上|以下|分别|各自|可以不用|可以不|不必|无需|无须");
 private static final Pattern ADJACENT=Pattern.compile("\\s*[:：]?\\s*(?:(?:打|取|要|用|留)[ \\t]*)?");
 private static String text(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).replace('\u2212','-');}
 static String applyExplicitCorrections(String raw){
  String t=text(raw);String prev;
  do{prev=t;t=removeExplicitCorrections(t);}while(!prev.equals(t));
  return t;
 }
 // Ambiguous "不是……而是……" is contrast unless the speaker explicitly retracts it.
 private static String removeExplicitCorrections(String s){
  Matcher correction=CORRECTION.matcher(s), quote=QUOTE.matcher(s);
  List<int[]> quoted=new ArrayList<>();
  while(quote.find())quoted.add(new int[]{quote.start(),quote.end()});
  StringBuffer out=new StringBuffer();
  while(correction.find()){
   boolean literal=false;
   for(int[] q:quoted)if(q[0]<correction.end()&&correction.start()<q[1]){literal=true;break;}
   if(!literal)correction.appendReplacement(out,"");
  }
  correction.appendTail(out);
  return out.toString();
 }
 private static List<String> negatives(String s){
  List<String> out=new ArrayList<>();Matcher m=NEG.matcher(s);
  while(m.find()){
   String marker=m.group(1),action=m.group(2);
   if("不是".equals(marker))out.add("不是");
   else if(action==null)out.add(marker);
   else {
    List<String> targets=new ArrayList<>();
    int boundary=m.start();
    while(boundary>0&&"。；！？!?，,;：:\n\r".indexOf(s.charAt(boundary-1))<0)boundary--;
    Matcher names=TARGET.matcher(s.substring(boundary,m.start()));
    while(names.find())targets.add(names.group().toLowerCase(java.util.Locale.ROOT));
    Matcher suffix=SUFFIX_TARGET.matcher(s.substring(m.end()));
    if(suffix.lookingAt()){
     names=TARGET.matcher(suffix.group());
     while(names.find())targets.add(names.group().toLowerCase(java.util.Locale.ROOT));
    }
    java.util.Collections.sort(targets);
    out.add(("暂不".equals(marker)?"暂不":"!") + ("更改".equals(action)?"修改":action) + targets);
   }
  }
  java.util.Collections.sort(out);
  return out;
 }
 private static List<String> scopes(String s){
  List<String> out=new ArrayList<>();Matcher m=SCOPE.matcher(s);
  while(m.find()){
   String op=m.group(),tail=s.substring(m.end());
   Matcher gap=ADJACENT.matcher(tail);gap.lookingAt();
   Matcher amount=TOKEN.matcher(tail);amount.region(gap.end(),tail.length());
   switch(op){
    case "最多":case "至多":case "不多于":case "不得超过":case "不能超过":case "不能大于":op="不超过";break;
    case "最少":case "不少于":case "不小于":case "不低于":op="至少";break;
    case "大于":case "高于":op="超过";break;
    case "少于":case "低于":op="小于";break;
    case "只限":op="仅限";break;
    case "只允许":op="仅允许";break;
    case "只在":op="仅在";break;
    case "以后":op="之后";break;
    case "之内":op="以内";break;
    case "各自":op="分别";break;
   }
   out.add(op+(amount.lookingAt()?":"+tokens(amount.group()):""));
  }
  return out;
 }
 // “有一点小”和“调大一点”指程度；没有明确修饰语的“一点”仍按时间保护。
 private static final Pattern DEGREE=Pattern.compile(
   "(?<=有)一点(?=[儿点大小快慢高低轻重难容易奇怪贵便宜长短冷热差好累卡远近]|[，。！？,!?]|$)"
   +"|(?<=[大小快慢高低轻重长短冷热远近])一点(?=[儿点，。！？,!?]|$)"
   +"|(?<=稍微)一点儿?");
 static List<String> tokens(String value){
  Matcher m=TOKEN.matcher(DEGREE.matcher(text(value)).replaceAll(" "));List<String> result=new ArrayList<>();
  while(m.find()){
   String t=m.group().replaceAll("\\s+","").replace("块钱","元").replace("千克","公斤").replace("公分","厘米").replace("千米","公里").toLowerCase(java.util.Locale.ROOT);
   if(t.endsWith("mm"))t=t.substring(0,t.length()-2)+"毫米";
   else if(t.endsWith("cm"))t=t.substring(0,t.length()-2)+"厘米";
   else if(t.endsWith("km"))t=t.substring(0,t.length()-2)+"公里";
   // A spoken "v" is optional; every segment and trailing zero of the version still matters.
   if(t.startsWith("v"))t=t.substring(1);
   result.add(t);
  }
  return result;
 }
 // Only collapse bare, adjacent, exactly repeated print/count clauses. A third
 // clause can only be a stock print format, never an object, added amount or instruction.
 private static final String PRINT_ACTION="(?:打印|打)";
 private static final String PRINT_COUNT="(?:[0-9]+|[一二两三四五六七八九十百千]+)[ \\t]*份";
 private static final Pattern PRINT_STUTTER=Pattern.compile("(^|[。！？!?;\\r\\n])[ \\t]*(?:请[ \\t]*)?(?:先[ \\t]*)?(("+PRINT_ACTION+")[ \\t]*("+PRINT_COUNT+"))[ \\t]*,[ \\t]*\\3[ \\t]*\\4[ \\t]*(?:,[ \\t]*(?:黑白|彩色)(?:单面|双面)?[ \\t]*)?(?=$|[。！？!?;\\r\\n])");
 private static final String ORDER_ACTION="备份|刷入|保存|提交|安装|重启|导出|删除|检查|确认|发送|打印|部署";
 private static final String ORDER_START="(?:^|[,。！？!?;:\\r\\n])[ \\t]*(?:请[ \\t]*)?";
 private static final String ORDER_END="[ \\t]*(?=$|[,。！？!?;\\r\\n])";
 private static final Pattern FIRST_THEN=Pattern.compile(ORDER_START+"先[ \\t]*("+ORDER_ACTION+")[ \\t]*,?[ \\t]*(?:然后再?|再)[ \\t]*("+ORDER_ACTION+")"+ORDER_END);
 private static final Pattern DONE_THEN=Pattern.compile(ORDER_START+"("+ORDER_ACTION+")(?:完成|完|好)[ \\t]*,?[ \\t]*再[ \\t]*("+ORDER_ACTION+")"+ORDER_END);
 private static boolean intersectsQuote(String s,int start,int end){
  Matcher m=QUOTE.matcher(s);
  while(m.find())if(m.start()<end&&start<m.end())return true;
  return false;
 }
 private static List<String> repeatedPrintTokens(String intended){
  Matcher m=PRINT_STUTTER.matcher(intended);StringBuilder b=new StringBuilder();int copied=0;
  while(m.find()){
   if(intersectsQuote(intended,m.start(),m.end()))continue;
   b.append(intended,copied,m.end(2));
   copied=m.end();
  }
  return tokens(b.append(intended,copied,intended.length()).toString());
 }
 private static java.util.Set<String> orderPairs(String s){
  java.util.Set<String> pairs=new java.util.HashSet<>();
  for(Pattern p:new Pattern[]{FIRST_THEN,DONE_THEN}){
   Matcher m=p.matcher(s);
   while(m.find())if(!m.group(1).equals(m.group(2))&&!intersectsQuote(s,m.start(),m.end()))pairs.add(m.group(1)+":"+m.group(2));
  }
  return pairs;
 }
 private static boolean reversesExplicitOrder(String intended,String out){
  java.util.Set<String> before=orderPairs(intended),after=orderPairs(out);
  for(String pair:before){
   int end=pair.indexOf(':');String backward=pair.substring(end+1)+":"+pair.substring(0,end);
   if(!before.contains(backward)&&after.contains(backward))return true;
  }
  return false;
 }
 // Restore simple, provably equivalent spoken integers in their original script.
 // Do not guess decimals, leading zeros, currencies, phone numbers or versions.
 static String restore(String raw,String edited){
  if(preserves(raw,edited))return edited;
  String intended=applyExplicitCorrections(raw);
  List<String> original=tokens(intended);
  List<String> repeated=repeatedPrintTokens(intended);
  if(repeated.size()==tokens(edited).size())original=repeated;
  Matcher m=TOKEN.matcher(edited);
  StringBuffer result=new StringBuffer();int i=0;
  while(m.find()){
   if(i>=original.size())return edited;
   String before=original.get(i++),after=m.group();
   Matcher spoken=SIMPLE.matcher(before);
   if(!spoken.matches())continue;
   String n=spoken.group(1);
   int value="零一二三四五六七八九".indexOf(n.charAt(0)=='两'?'二':n.charAt(0));
   if(value<1)continue;
   if(n.length()==2)value*=n.charAt(1)=='十'?10:n.charAt(1)=='百'?100:1000;
   if(after.replace(" ","").equals(value+spoken.group(2)))m.appendReplacement(result,Matcher.quoteReplacement(before));
  }
  m.appendTail(result);
  return preserves(raw,result.toString())?result.toString():edited;
 }
 private static final Pattern SIMPLE=Pattern.compile("([一二两三四五六七八九][十百千]?)(元|点|份|张|件|个|台|天|小时|分钟|秒|页)");
 static boolean preserves(String source,String edited){
  String intended=applyExplicitCorrections(source);String out=text(edited);
  List<String> actual=tokens(out);
  if(!tokens(intended).equals(actual)&&!repeatedPrintTokens(intended).equals(actual))return false;
  return negatives(intended).equals(negatives(out))&&scopes(intended).equals(scopes(out))&&!reversesExplicitOrder(intended,out);
 }
}
