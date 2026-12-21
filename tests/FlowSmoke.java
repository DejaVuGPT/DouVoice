package app.douvoice.ime;
public class FlowSmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  check(Flow.inserted(2,1,1,"甲到家乙","到家"));
  check(Flow.inserted(3,1,2,"甲😀乙","😀"));
  check(!Flow.inserted(2,1,1,"甲乙到家","到家"));
  check(!Flow.inserted(2,1,1,"甲到家到家乙","到家"));
  check(!Flow.inserted(2,-1,1,null,"到家"));
  check(!DraftGuard.preserves("看 https://example.org/a","看 https://example.org/b"));
  check(Flow.recoverable(new java.net.UnknownHostException()));
  check(!Flow.recoverable(new javax.net.ssl.SSLException("test")));
  check(!Flow.recoverable(new java.net.ProtocolException()));
  System.out.println("PASS insert verification, URL and transport guards");
 }
}
