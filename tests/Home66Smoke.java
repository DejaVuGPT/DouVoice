package app.douvoice.ime;
public class Home66Smoke {
 static void check(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[]args){
  RecentWindow w=new RecentWindow();
  check(w.getLimit()==10 && w.footer(0)==null && w.footer(10)==null);
  RecentWindow.More more=w.footer(11);
  check(w.append(more) && !w.append(more) && w.getLimit()==20);
  check(w.footer(19)==null && w.append(w.footer(21)) && w.getLimit()==30);
  w.reset();
  check(w.getLimit()==10);
  System.out.println("PASS incremental loading and duplicate tap handling");
 }
}
