package app.douvoice.ime;

import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import javax.net.ssl.SSLException;
import org.json.JSONException;

final class VoiceErrors {
 static String offline(int code) {
  switch(code){
   case 3: return "麦克风录音失败（3）。请检查麦克风或关闭正在录音的应用。";
   case 6: case 7: return "没听清（"+code+"）。请在显示「正在听」后再说。";
   case 8: return "系统识别服务正忙（8），请稍后重试。";
   case 9: return "未获得麦克风权限（9），请到权限与自检开启。";
   case 12: return "手机的离线识别不支持中文（12）。请配置语音转写 API。";
   case 13: return "手机缺少中文离线语音包（13）。可安装语音包，或配置语音转写 API。";
   default: return "手机离线识别失败（"+code+"）。可在设置切换到语音转写 API。";
  }
 }
 static String api(Exception e){
  if(e instanceof Echo.Rejected)return "语音服务拒绝了转写请求，请检查模型、权限和额度。";
  if(e instanceof Net.HttpError){
   int code=((Net.HttpError)e).code;
   if(code==401||code==403)return "语音接口拒绝访问（"+code+"），请检查转写 Key 和权限。";
   if(code==404)return "找不到语音接口或模型（404），请检查地址和模型名。";
   if(code==429)return "语音接口限流或额度不足（429）。";
   return "语音接口请求失败（HTTP "+code+"）。";
  }
  if(e instanceof SocketTimeoutException)return "连接或等待语音接口超时。请检查网络和服务状态。";
  if(e instanceof UnknownHostException)return "无法解析语音接口域名。请检查地址、网络或 DNS。";
  if(e instanceof SSLException)return "语音接口的安全连接失败，请检查地址和证书。";
  if(e instanceof JSONException)return "语音接口返回格式不兼容，需返回 text 字段。";
  return "无法连接语音接口。请检查转写地址、网络和服务状态。";
 }
}
