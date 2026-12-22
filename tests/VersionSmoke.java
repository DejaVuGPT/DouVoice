package app.douvoice.ime;
public final class VersionSmoke {
 public static void main(String[] args) {
  for(String variant:new String[]{"lite","ocr"}) {
   if(!VersionLabel.format("0.1.62",variant).equals("版本 0.1.62"+(variant.equals("ocr")?" Plus":""))) throw new AssertionError();
  }
  for(boolean enabled:new boolean[]{true,false}) for(boolean english:new boolean[]{true,false}){
   if(!Translate.label(enabled,english).equals(enabled&&english?"中转英":"中文"))throw new AssertionError();
   if(Translate.english(enabled,english)!=(enabled&&english))throw new AssertionError();
  }
  System.out.println("PASS version labels, Chinese default, English selection, AI off");
 }
}
