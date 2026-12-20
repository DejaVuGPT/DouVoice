package app.douvoice.ime;
public final class BubbleSizeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(BubbleRules.diameter(0,0)==48&&BubbleRules.diameter(0,1)==54&&BubbleRules.diameter(0,2)==66);
  check(BubbleRules.diameter(0,-1)==54&&BubbleRules.diameter(1,2)==48&&BubbleRules.diameter(200,0)==76);
  for(int size=BubbleRules.MIN_DIAMETER;size<=BubbleRules.MAX_DIAMETER;size++){
   check(BubbleRules.diameter(size,2)==size);
   check(BubbleRules.position(0,390,size,8)==8);
   check(BubbleRules.position(1,390,size,8)==BubbleRules.edge(390,size,8));
   check(Math.abs(BubbleRules.positionFraction(BubbleRules.position(.6f,390,size,8),390,size,8)-.6f)<.004);
   check(BubbleRules.bottom(900,620,size,8,46)+size==612);
   check(BubbleRules.bottom(900,900,size,8,46)+size==854);
  }
  System.out.println("PASS bubble size, relative drag position, screen edge and keyboard clearance");
 }
}
