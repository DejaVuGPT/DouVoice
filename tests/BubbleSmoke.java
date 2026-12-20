package app.douvoice.ime;
public final class BubbleSmoke {
 static void c(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args){
  c(BubbleRules.alpha(45)==.55f);c(BubbleRules.alpha(100)==.2f);c(BubbleRules.alpha(-5)==1f);
  c(BubbleRules.position(.5f,390,54,8)==168);
  c(BubbleRules.position(.25f,390,54,8)==88);
  c(BubbleRules.position(2,390,54,8)==328);
  c(BubbleRules.position(-1,390,54,8)==8);
  c(BubbleRules.show(false,false,false,true,false)); // Gboard editor with no qualifying accessibility node
  c(BubbleRules.show(false,false,false,false,true));
  c(BubbleRules.show(true,false,false,false,false));
  c(BubbleRules.show(false,false,true,false,false));
  c(!BubbleRules.show(true,true,true,true,true)); // password block wins even in preview
  c(!BubbleRules.show(false,false,false,false,false));
  c(BubbleRules.target(true,true,"a","a",-1,-1,true,true,false,3,3,3,3,-1));
  c(BubbleRules.target(true,true,"a","a",42,42,false,false,false,3,3,3,3,-1));
  c(!BubbleRules.target(true,false,"a","a",42,42,true,true,false,3,3,3,3,-1));
  c(!BubbleRules.target(true,true,"a","a",42,42,true,false,false,3,3,3,3,-1));
  c(!BubbleRules.target(true,true,"a","a",42,42,true,true,false,3,3,4,4,-1));
  c(!BubbleRules.target(true,true,"a","a",42,42,true,true,false,3,3,3,3,0));
  c(!BubbleRules.target(true,true,"a","b",42,42,true,true,false,3,3,3,3,-1));
  c(!BubbleRules.target(true,true,"a","a",-1,-1,false,false,false,3,3,3,3,-1));
  c(BubbleRules.target(true,true,"a","a",0,0,false,false,true,-1,-1,-1,-1,-1));
  c(!BubbleRules.target(true,true,"a","a",0,0,false,false,false,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"a","a",0,0,true,false,true,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"a","a",0,0,false,false,true,0,0,1,1,-1));
  c(!BubbleRules.target(false,true,"a","a",0,0,false,false,true,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"a","b",0,0,false,false,true,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"a","a",42,42,false,false,false,-1,-1,-1,-1,-1));
  c(BubbleRules.emptyFieldFallback(true,true,true,true,true,true,false));
  c(!BubbleRules.emptyFieldFallback(false,true,true,true,true,true,false));
  c(!BubbleRules.emptyFieldFallback(true,false,true,true,true,true,false));
  c(!BubbleRules.emptyFieldFallback(true,true,false,true,true,true,false));
  c(!BubbleRules.emptyFieldFallback(true,true,true,false,true,true,false));
  c(!BubbleRules.emptyFieldFallback(true,true,true,true,false,true,false));
  c(!BubbleRules.emptyFieldFallback(true,true,true,true,true,false,false));
  c(!BubbleRules.emptyFieldFallback(true,true,true,true,true,true,true));
  c(BubbleRules.target(true,true,"app","app",44,0,true,true,false,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"app","app",44,0,false,false,true,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"app","app",44,0,true,true,false,0,0,2,2,-1));
  c(!BubbleRules.target(true,false,"app","app",44,0,true,true,false,0,0,0,0,-1));
  c(!BubbleRules.target(true,true,"app","other",44,0,true,true,false,0,0,0,0,-1));
  c(BubbleRules.customTextNode(true,true,0,false));
  c(!BubbleRules.customTextNode(true,false,0,false));
  c(!BubbleRules.customTextNode(false,true,0,false));
  c(!BubbleRules.customTextNode(true,true,2,false));
  c(BubbleRules.noNewSelection(0,0,-1,-1));
  c(!BubbleRules.noNewSelection(1,1,0,0));
  c(!BubbleRules.noNewSelection(-1,-1,1,1));
  c(BubbleRules.retryAtFocusedEditor(true,true,true,false));
  c(BubbleRules.retryAtFocusedEditor(true,false,false,true));
  c(!BubbleRules.retryAtFocusedEditor(false,true,true,true));
  c(!BubbleRules.retryAtFocusedEditor(true,false,true,false));
  c(!BubbleRules.retryAtFocusedEditor(true,true,false,false));
  c(BubbleRules.canRefocus(true,true,true,false,true,false));
  c(!BubbleRules.canRefocus(false,true,true,false,true,false));
  c(!BubbleRules.canRefocus(true,false,true,false,true,false));
  c(!BubbleRules.canRefocus(true,true,false,false,true,false));
  c(!BubbleRules.canRefocus(true,true,true,true,true,false));
  c(!BubbleRules.canRefocus(true,true,true,false,false,false));
  c(!BubbleRules.canRefocus(true,true,true,false,true,true));
  System.out.println("PASS bubble visibility, editor continuity, and guarded empty-field fallback");
 }
}
