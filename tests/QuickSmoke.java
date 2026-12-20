package app.douvoice.ime;
public class QuickSmoke {
 public static void main(String[] args){
  for(String s:new String[]{"好的","收到。","没问题！","谢谢你","可以了","明天见。"})
   if(!SpeechClean.ready(s,""))throw new AssertionError(s);
  for(String s:new String[]{"好好","好的？","好，不对","收到，先别发","我我我","350元","很重要很重要","谢谢谢谢","你好","不行","明天见小王",""})
   if(SpeechClean.ready(s,""))throw new AssertionError(s);
  if(SpeechClean.ready("好的","词表"))throw new AssertionError();
  System.out.println("PASS 19 local reply and editor routing cases");
 }
}
