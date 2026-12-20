package app.douvoice.ime;
public final class VersionSmoke {
 public static void main(String[] args) {
  for(String channel:new String[]{"lab","community"}) for(String variant:new String[]{"lite","ocr"}) {
   String label=VersionLabel.format("0.1.48",variant,"app.douvoice.ime."+channel);
   if(!label.equals("版本 0.1.48"+(variant.equals("ocr")?" Plus":"")+" · "+(channel.equals("lab")?"私测":"社区")))throw new AssertionError();
  }
  if(!VersionLabel.format("0.2.0","lite","other").equals("版本 0.2.0"))throw new AssertionError();
  System.out.println("PASS version, flavor and channel label");
 }
}
