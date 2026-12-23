package app.douvoice.ime;
public class Home66Smoke {
 static void check(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[]args){
  check(HomePages.count(0)==1 && HomePages.count(10)==1 && HomePages.count(11)==2 && HomePages.count(100)==10);
  check(HomePages.clamp(9,1)==0 && HomePages.clamp(-1,30)==0 && HomePages.clamp(2,30)==2);
  System.out.println("PASS ten-record pages, empty and shrinking collection bounds");
 }
}
