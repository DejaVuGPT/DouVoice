package app.douvoice.ime;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DraftGuard {
 private static final String SEP="[-./:：]";
 private static final String UNITS="个百分点|万元|亿元|美元|元|块钱|人民币|小时|分钟|秒|公斤|千克|毫克|厘米|毫米|公分|公里|米|年|月|日|号|点|分|页|张|份|件|个|台|天|周|岁|GB|MB|TB|Hz|kHz|MHz|GHz|%|℃";
 private static final String NUMBER="(?:[vV][ ]*)?(?:[+−-][ ]*)?[0-9]+(?:[ ]*"+SEP+"[ ]*[0-9]+)*(?:[ ]*(?:"+UNITS+"))?";
 private static final String HAN="[零〇一二两三四五六七八九十百千万亿]+(?:点[零〇一二两三四五六七八九]+)?[ ]*(?:"+UNITS+")";
 private static final Pattern TOKEN=Pattern.compile("(?:[¥$€￥][ ]*)?(?:"+NUMBER+"|"+HAN+")", Pattern.CASE_INSENSITIVE);
 private static final String NUM_CHUNK="(?:"+NUMBER+"|"+HAN+")";
 private static final Pattern CORRECTION=Pattern.compile("("+NUM_CHUNK+")\\s*[,，。;；、]?\\s*(?:(?:啊|呃|嗯|那个)[,，。 ]*)?(?:不对|说错了|我说错了|改成)\\s*[,，。;；、]?\\s*(?:应该是|是|改成)?\\s*(?="+NUM_CHUNK+")",Pattern.CASE_INSENSITIVE);
 private static final Pattern NOT_BUT=Pattern.compile("不是\\s*("+NUM_CHUNK+")\\s*[,，;；、]?\\s*(?:而是|是|改成)\\s*(?="+NUM_CHUNK+")",Pattern.CASE_INSENSITIVE);
 private static final Pattern NEG=Pattern.compile("先别|不要|不能|不许|禁止|别发|不发|勿发|暂不|先不|不得");
 private static String text(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).replace('\u2212','-');}
 static String applyExplicitCorrections(String raw){
  String t=text(raw);String prev;
  do{prev=t;t=CORRECTION.matcher(NOT_BUT.matcher(t).replaceAll("")).replaceAll("");}while(!prev.equals(t));
  return t;
 }
 // “有一点小”和“调大一点”指程度；没有明确修饰语的“一点”仍按时间保护。
 private static final Pattern DEGREE=Pattern.compile(
   "(?<=有)一点(?=[儿点大小快慢高低轻重难容易奇怪贵便宜长短冷热差好累卡远近]|[，。！？,!?]|$)"
   +"|(?<=[大小快慢高低轻重长短冷热远近])一点(?=[儿点，。！？,!?]|$)"
   +"|(?<=稍微)一点儿?");
 static List<String> tokens(String value){
  Matcher m=TOKEN.matcher(DEGREE.matcher(text(value)).replaceAll(" "));List<String> result=new ArrayList<>();
  while(m.find()){
   String t=m.group().replaceAll("\\s+","").replace("块钱","元").replace("千克","公斤").replace("公分","厘米").toLowerCase(java.util.Locale.ROOT);
   // A spoken "v" is optional; every segment and trailing zero of the version still matters.
   if(t.startsWith("v"))t=t.substring(1);
   result.add(t);
  }
  return result;
 }
 // Restore simple, provably equivalent spoken integers in their original script.
 // Do not guess decimals, leading zeros, currencies, phone numbers or versions.
 static String restore(String raw,String edited){
  if(preserves(raw,edited))return edited;
  List<String> original=tokens(applyExplicitCorrections(raw));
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
  if(!tokens(intended).equals(tokens(out)))return false;
  return !NEG.matcher(intended).find()||NEG.matcher(out).find();
 }
}
