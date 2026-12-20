package app.douvoice.ime;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Repair only output-introduced adjacent duplicates evidenced by one complete source clause. */
final class PolishRepair {
 private static final Pattern CLAUSE=Pattern.compile("([^，,。；;！!？?\\r\\n]+)([，,。；;！!？?\\r\\n]*)");
 private static final Pattern SPACES=Pattern.compile("[ \\t\\u3000]+");
 private static final Pattern PLAIN_HAN=Pattern.compile("[\\p{IsHan}]{6,80}");
 private static final Pattern LITERAL=Pattern.compile("[“”‘’「」『』\"\\x60]|逐字|原样|照着念|明确重复|反复强调");
 private static final Pattern SENSITIVE=Pattern.compile("不|别|没有|未|无|勿|仅|只|都|各|依次|然后|接着|另外|同时|因此|但是|而是|相反|如果|除非|先|再|撤回|更正|改口|改成|改为|说错|重复|强调|特别|务必|必须|一定|千万|真的|确认|上传|下载|发送|发给|提交|转给|转到|切到|发布|部署|运行|删除|备份|导入|导出|格式化|微信|钉钉|飞书|保存到|目录|地址|路径");
 private static final Pattern CORRECTION=Pattern.compile("不对|说错了|我说错了|改成|改为|更正|收回|撤回|重说|不是.{0,80}而是");
 private static final Pattern SEPARATOR=Pattern.compile("[，,。；;]+");
 private static class Part {
  final int bodyEnd,end;
  final String body,separator,key;
  Part(int bodyEnd,int end,String body,String separator){
   this.bodyEnd=bodyEnd;this.end=end;this.body=body;this.separator=separator;key=key(body);
  }
 }
 private static String key(String s){return SPACES.matcher(s).replaceAll("");}
 private static List<Part> clauses(String s){
  List<Part> out=new ArrayList<>(); Matcher m=CLAUSE.matcher(s);
  while(m.find()){
   Part p=new Part(m.end(1),m.end(),m.group(1),m.group(2));
   if(!p.key.isEmpty())out.add(p);
  }
  return out;
 }
 static String introducedDuplicates(String source,String edited){
  if(source.length()>12000||edited.length()>12000||LITERAL.matcher(source).find()||LITERAL.matcher(edited).find()
    ||CORRECTION.matcher(source).find()||CORRECTION.matcher(edited).find())return edited;
  Set<String> sourceClauses=new HashSet<>();
  for(Part p:clauses(source))sourceClauses.add(p.key);
  String normalized=key(source);
  List<Part> parts=clauses(edited);
  StringBuilder result=new StringBuilder(edited.length());
  int cursor=0;
  for(int i=0;i+1<parts.size();i++){
   Part first=parts.get(i);
   String key=first.key;
   if(!key.equals(parts.get(i+1).key)||!sourceClauses.contains(key)||!PLAIN_HAN.matcher(key).matches()
     ||SENSITIVE.matcher(key).find()||!SEPARATOR.matcher(first.separator).matches())continue;
   int occurrence=normalized.indexOf(key);
   if(occurrence<0||normalized.indexOf(key,occurrence+1)>=0)continue;
   int last=i;
   while(last+1<parts.size()&&SEPARATOR.matcher(parts.get(last).separator).matches()
     &&key.equals(parts.get(last+1).key)
     &&(parts.get(last+1).separator.isEmpty()||SEPARATOR.matcher(parts.get(last+1).separator).matches()))last++;
   if(last==i)continue;
   Part duplicate=parts.get(last);
   result.append(edited,cursor,first.bodyEnd).append(duplicate.separator);
   cursor=duplicate.end; i=last;
  }
  if(cursor==0)return edited;
  String repaired=result.append(edited,cursor,edited.length()).toString();
  return DraftGuard.preserves(edited,repaired)&&DraftGuard.preserves(repaired,edited)?repaired:edited;
 }
}
