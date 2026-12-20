package app.douvoice.ime;

final class CardBounds {
 static int move(int origin,float delta,int screen,int card,int margin){
  int max=Math.max(0,screen-card);
  int inset=Math.min(Math.max(0,margin),max/2);
  return Math.max(inset,Math.min(max-inset,origin+Math.round(delta)));
 }
}
