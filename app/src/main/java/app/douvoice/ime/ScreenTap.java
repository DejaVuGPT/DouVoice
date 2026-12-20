package app.douvoice.ime;
final class ScreenTap {
 static final long GAP=300;
 private long firstUp;
 private int window=-1;
 void start(long up,int id){firstUp=up;window=id;}
 void cancel(){window=-1;}
 boolean takeSecond(long down,int current){
  boolean match=window>=0&&window==current&&down>=firstUp&&down-firstUp<GAP;
  cancel();
  return match;
 }
 int takeSingle(){int id=window;cancel();return id;}
 static boolean quick(long down,long up){return up>=down&&up-down<=GAP;}
}
