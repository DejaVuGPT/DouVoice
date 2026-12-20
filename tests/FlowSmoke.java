package app.douvoice.ime;
import java.util.Map;
public class FlowSmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  check(Flow.local("我已经到家了。","","均衡"));
  check(Flow.local("我晚点联系你","","极速"));
  check(!Flow.local("我晚点联系你","","均衡"));
  check(!Flow.local("收到","","深度"));
  check(!Flow.local("我已经到家了","家","均衡"));
  for(String s:new String[]{"我我我到家了","不是明天，是今天","先别发","我到家了吗","我到家了，另外还有","再打3份","我到家了我到家了"})
   check(!Flow.local(s,"","极速"));
  check(Flow.prompt("a","深度").contains("分段"));
  check(Flow.prompt("base","均衡").equals("base"));
  check(new SessionConfig(Map.of(Flow.PREF,"极速")).getString(Flow.PREF,"").equals("极速"));
  check(Flow.inserted(2,1,1,"甲到家乙","到家"));
  check(Flow.inserted(3,1,2,"甲😀乙","😀"));
  check(!Flow.inserted(2,1,1,"甲乙到家","到家"));
  check(!Flow.inserted(2,1,1,"甲到家到家乙","到家"));
  check(!Flow.inserted(2,-1,1,null,"到家"));
  check(!DraftGuard.preserves("看 https://example.org/a","看 https://example.org/b"));
  check(Flow.recoverable(new java.net.UnknownHostException()));
  check(!Flow.recoverable(new javax.net.ssl.SSLException("test")));
  check(!Flow.recoverable(new java.net.ProtocolException()));
  System.out.println("PASS 048 modes, routing, draft selection, URL and transport guards");
 }
}
