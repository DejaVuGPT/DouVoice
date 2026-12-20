package app.douvoice.ime;
public final class BubbleSizeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(BubbleRules.diameter(1)==54&&BubbleRules.diameter(-1)==54);
  for(int size:new int[]{BubbleRules.diameter(0),BubbleRules.diameter(1),BubbleRules.diameter(2)}){
   check(BubbleRules.position(0,390,size,8)==8);
   check(BubbleRules.position(1,390,size,8)==BubbleRules.edge(390,size,8));
   check(Math.abs(BubbleRules.positionFraction(BubbleRules.position(.6f,390,size,8),390,size,8)-.6f)<.004);
   check(BubbleRules.bottom(900,620,size,8,46)+size==612);
   check(BubbleRules.bottom(900,900,size,8,46)+size==854);
  }
  check(BubbleRules.diameter(0)<BubbleRules.diameter(1)&&BubbleRules.diameter(1)<BubbleRules.diameter(2));
  System.out.println("PASS bubble size, relative drag position, screen edge and keyboard clearance");
 }
}
