package app.douvoice.ime;
public class EditionSmoke {
 public static void main(String[]args){
  String f=BuildConfig.FLAVOR;
  if(BuildConfig.VERSION_CODE!=74||!BuildConfig.APPLICATION_ID.equals("app.douvoice.ime.community")||!BuildConfig.VERSION_NAME.equals("0.1.69")||
      !java.util.Set.of("lite","ocr").contains(f)||
      !BuildConfig.TRANSLATION) throw new AssertionError(f);
  String text=VersionLabel.format(BuildConfig.VERSION_NAME,f);
  if(!text.equals("版本 0.1.69"+(f.startsWith("ocr")?" Plus":"")))throw new AssertionError(text);
  System.out.println("PASS "+f+" "+text);
 }
}
