package app.douvoice.ime;
public final class DraftGuardSmoke {
 static void yes(String a,String b){if(!DraftGuard.preserves(a,b))throw new AssertionError(a+" / "+b+" / "+DraftGuard.tokens(DraftGuard.applyExplicitCorrections(a)));}
 static void no(String a,String b){if(DraftGuard.preserves(a,b))throw new AssertionError(a+" / "+b);}
 public static void main(String[] args){
  yes("2026，不对，是 2027 年，先别发，试一试。","2027年，先别发，试一试。");
  yes("不是0.5.63，而是0.5.64，先别部署","不是 0.5.63，而是 0.5.64。先别部署。");
  yes("v0.1.3，25％","0.1.3，25%");
  yes("呃，需要三份，那个，金额38块钱","三份，金额38元。");
  yes("先别发，先看看","先看看，不要发。");
  yes("今天 17:05 发第03页","今天17:05发第03页。");
  yes("先拿 2GB，再拿 8GB","先拿2 GB，再拿8 GB。");
  no("还是 2027 年，先别发","还是 2026 年，先别发");
  no("2027 年，先别发","2027 年，发了");
  no("0.50.3","0.5.3");
  no("要 12%","要 12");
  no("五份","六份");
  no("先检查一下","1. 先检查一下");
  no("14:30","14:03");
  no("先发 2 张，再发 3 张","先发 3 张，再发 2 张");
  no("¥ 200","¥ 220");
  yes("有一点小，有一点小，调大一点。","有点小，调大一点。");
  yes("声音小一点，再小一点。","声音再小一点。");
  no("下午一点小王来开会。","下午两点小王来开会。");
  no("一点开会，调大一点。","调大一点。");
  no("十一点开会","一点开会");
  System.out.println("PASS 21 date, version, amount, quantity, ordering and correction guards");
 }
}
