package com.boxhibi.bankaibox;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.*;
import android.graphics.Color;
import android.net.Uri;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

public class PreviewActivity extends Activity {
    private WebView web;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private static final String ORIGIN="https://appassets.androidplatform.net/";
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        web=new WebView(this);web.setBackgroundColor(Color.BLACK);setContentView(web);
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSupportMultipleWindows(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                Uri url=request.getUrl();
                if("https".equals(url.getScheme())&&"appassets.androidplatform.net".equals(url.getHost())){
                    String path=url.getPath();String asset="/index.html".equals(path)?"index.html":"/repositories.js".equals(path)?"repositories.js":"/catalog.js".equals(path)?"catalog.js":null;
                    if(asset!=null)try{return new WebResourceResponse(asset.endsWith(".js")?"application/javascript":"text/html","UTF-8",getAssets().open(asset));}catch(IOException ignored){}
                    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
        });
        web.addJavascriptInterface(new Bridge(),"BankaiNative");web.loadUrl(ORIGIN+"index.html");
    }
    private static URL validated(String address)throws Exception{
        URL url=new URL(address);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getRef()!=null||url.getHost().isEmpty()||(url.getPort()!=-1&&url.getPort()!=443))throw new IOException("URL HTTPS inválida");
        for(InetAddress a:InetAddress.getAllByName(url.getHost())){
            if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())throw new IOException("Dirección local no permitida");
            byte[] bytes=a.getAddress();if(bytes.length==16&&(bytes[0]&0xfe)==0xfc)throw new IOException("Dirección local no permitida");
        }return url;
    }
    private class Bridge{
        @JavascriptInterface public void openEngine(){runOnUiThread(()->startActivity(new Intent(PreviewActivity.this,MainActivity.class)));}
        @JavascriptInterface public void openArchive(String id,String title){
            if(id==null||!id.matches("[A-Za-z0-9._-]{1,200}"))return;
            runOnUiThread(()->{Intent i=new Intent(PreviewActivity.this,MainActivity.class);i.putExtra("archiveId",id);i.putExtra("archiveTitle",title);startActivity(i);});
        }
        @JavascriptInterface public void openDownloads(){
            runOnUiThread(()->{Intent i=new Intent(PreviewActivity.this,MainActivity.class);i.putExtra("showDownloads",true);startActivity(i);});
        }
        @JavascriptInterface public void openCatalog(String name,String url){
            runOnUiThread(()->{Intent intent=new Intent(PreviewActivity.this,MainActivity.class);intent.putExtra("catalogName",name);intent.putExtra("catalogUrl",url);startActivity(intent);});
        }
        @JavascriptInterface public void fetchRepository(String id,String address){
            if(!id.matches("[0-9]{1,12}"))return;
            io.execute(()->{
                String result="",error="";
                try{
                    HttpsURLConnection c=(HttpsURLConnection)validated(address).openConnection();
                    try{
                        c.setConnectTimeout(8000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
                        c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","BankaiBox/0.6");
                        int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);
                        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                            byte[] buffer=new byte[8192];int n;
                            while((n=in.read(buffer))!=-1){if(out.size()+n>1048576)throw new IOException("Índice demasiado grande");out.write(buffer,0,n);}
                            Object parsed=new org.json.JSONTokener(out.toString("UTF-8")).nextValue();if(!(parsed instanceof JSONObject)&&!(parsed instanceof org.json.JSONArray))throw new IOException("JSON inválido");result=parsed.toString();
                        }
                    }finally{c.disconnect();}
                }catch(Exception e){error=e.getMessage()==null?"Error de conexión":e.getMessage();}
                final String body=result,problem=error;
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&web!=null)web.evaluateJavascript("window.bankaiRepositoryResult("+JSONObject.quote(id)+","+JSONObject.quote(body)+","+JSONObject.quote(problem)+")",null);});
            });
        }
    }
    @Override public void onBackPressed(){
        if(web!=null)web.evaluateJavascript("(function(){if(document.querySelector('#sheet.on')){closeSheet();return true;}if(document.querySelector('#player.on')){stop();return true;}if(document.querySelector('#detail.on')){closeDetail();return true;}if(!document.querySelector('#home.on')){go('home');return true;}return false;})()",result->{if("false".equals(result))finish();});else super.onBackPressed();
    }
    @Override protected void onDestroy(){io.shutdownNow();if(web!=null){web.removeJavascriptInterface("BankaiNative");web.destroy();web=null;}super.onDestroy();}
}