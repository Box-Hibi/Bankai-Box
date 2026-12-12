package com.boxhibi.bankaibox;

import android.app.Activity;
import android.app.DownloadManager;
import android.database.Cursor;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.FrameLayout;
import android.content.SharedPreferences;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import androidx.media3.database.StandaloneDatabaseProvider;
import org.json.JSONArray;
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

@UnstableApi
public class PreviewActivity extends Activity {
    private TextureView video;
    private ExoPlayer engine;
    private SimpleCache cache;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private String mediaKey="",mediaTitle="",mediaUrl="";
    private boolean ended=false;
    private final java.util.concurrent.atomic.AtomicLong playRequest=new java.util.concurrent.atomic.AtomicLong();
    private SharedPreferences storage;
    private final Runnable pulse=new Runnable(){public void run(){if(engine!=null)emitState();handler.postDelayed(this,300);}};
    private void js(String call){if(web!=null&&!isDestroyed())web.evaluateJavascript(call,null);}
    private void emitState(){
        if(engine==null)return;
        JSONObject state=new JSONObject();
        try{
            state.put("position",Math.max(0,engine.getCurrentPosition()));state.put("duration",Math.max(0,engine.getDuration()));
            state.put("buffer",Math.max(0,engine.getBufferedPosition()));state.put("playing",engine.isPlaying());state.put("wanted",engine.getPlayWhenReady());state.put("loading",engine.getPlaybackState()==Player.STATE_BUFFERING||engine.getPlaybackState()==Player.STATE_IDLE);
            state.put("ended",engine.getPlaybackState()==Player.STATE_ENDED);
            state.put("width",engine.getVideoSize().width);state.put("height",engine.getVideoSize().height);
        }catch(Exception ignored){}
        js("window.bankaiVideoState&&window.bankaiVideoState("+state.toString()+")");
    }
    private void saveVideo(){if(engine!=null&&!mediaKey.isEmpty())storage.edit().putLong("pos:"+mediaKey,engine.getPlaybackState()==Player.STATE_ENDED?0:Math.max(0,engine.getCurrentPosition())).apply();}
    private void releaseVideo(){if(engine!=null){saveVideo();engine.clearVideoTextureView(video);engine.release();engine=null;}if(video!=null)video.setVisibility(View.INVISIBLE);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void startVideo(String key,String title,String url,long pos){
        releaseVideo();mediaKey=key;mediaTitle=title;mediaUrl=url;ended=false;
        video.setVisibility(View.VISIBLE);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setConnectTimeoutMs(10000).setReadTimeoutMs(20000).setUserAgent("BankaiBox/0.7");
        DataSource.Factory upstream=new DefaultDataSource.Factory(this,http),source=upstream;
        if(url.startsWith("https://"))try{
            if(cache==null)cache=new SimpleCache(new File(getCacheDir(),"bankai-stream-v2"),new LeastRecentlyUsedCacheEvictor(192L*1024*1024),new StandaloneDatabaseProvider(this));
            source=new CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        }catch(Exception ignored){}
        DefaultLoadControl load=new DefaultLoadControl.Builder().setBufferDurationsMs(15000,45000,1500,3000).build();
        engine=new ExoPlayer.Builder(this).setLoadControl(load).setMediaSourceFactory(new DefaultMediaSourceFactory(source)).build();
        engine.setVideoTextureView(video);
        engine.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException e){js("window.bankaiVideoError&&window.bankaiVideoError("+JSONObject.quote(e.getErrorCodeName())+")");}
            @Override public void onVideoSizeChanged(VideoSize size){fitVideo(size.width,size.height,false);}
            @Override public void onPlaybackStateChanged(int state){emitState();}
        });
        engine.setMediaItem(MediaItem.fromUri(url));engine.prepare();engine.seekTo(pos>=0?pos:storage.getLong("pos:"+key,0));engine.play();emitState();
    }
    private void fitVideo(int w,int h,boolean fill){
        if(w<=0||h<=0||video==null)return;
        int vw=video.getWidth(),vh=video.getHeight();if(vw<=0||vh<=0)return;
        float ratio=(float)w/h,display=(float)vw/vh;
        float sx=1,sy=1;if((ratio>display)!=fill)sy=display/ratio;else sx=ratio/display;
        android.graphics.Matrix m=new android.graphics.Matrix();m.setScale(sx,sy,vw/2f,vh/2f);video.setTransform(m);
    }
    private JSONObject downloadRegistry(){try{return new JSONObject(storage.getString("downloadRegistry","{}"));}catch(Exception e){return new JSONObject();}}
    private void sendDownloads(){
        JSONArray result=new JSONArray();JSONObject registry=downloadRegistry();DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        java.util.Iterator<String> keys=registry.keys();while(keys.hasNext()){String key=keys.next();JSONObject o=registry.optJSONObject(key);if(o==null)continue;
            long id=o.optLong("id",-1);try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
                if(c!=null&&c.moveToFirst()){JSONObject item=new JSONObject();item.put("key",key);item.put("title",o.optString("title","Video"));item.put("status",c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)));item.put("done",c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)));item.put("total",c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)));result.put(item);}
            }catch(Exception ignored){}
        }js("window.bankaiDownloads&&window.bankaiDownloads("+result.toString()+")");
    }

    private WebView web;
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private static final String ORIGIN="https://appassets.androidplatform.net/";
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        storage=getSharedPreferences("bankai",MODE_PRIVATE);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        video=new TextureView(this);video.setVisibility(View.INVISIBLE);root.addView(video,new FrameLayout.LayoutParams(-1,-1));
        web=new WebView(this);web.setBackgroundColor(Color.TRANSPARENT);root.addView(web,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        video.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(engine!=null)fitVideo(engine.getVideoSize().width,engine.getVideoSize().height,false);});
        handler.post(pulse);
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSupportMultipleWindows(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                Uri url=request.getUrl();
                if("https".equals(url.getScheme())&&"appassets.androidplatform.net".equals(url.getHost())){
                    String path=url.getPath();String asset="/index.html".equals(path)?"index.html":"/repositories.js".equals(path)?"repositories.js":"/catalog.js".equals(path)?"catalog.js":"/player.js".equals(path)?"player.js":null;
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
        @JavascriptInterface public void playVideo(String key,String title,String address,long pos){
            if(key==null||key.length()>300||title==null||address==null)return;
            long request=playRequest.incrementAndGet();io.execute(()->{try{validated(address);runOnUiThread(()->{if(!isDestroyed()&&request==playRequest.get())startVideo(key,title,address,pos);});}catch(Exception e){runOnUiThread(()->{if(request==playRequest.get())js("window.bankaiVideoError&&window.bankaiVideoError("+JSONObject.quote("URL de video inválida")+")");});}});
        }
        @JavascriptInterface public void stopVideo(){playRequest.incrementAndGet();runOnUiThread(()->releaseVideo());}
        @JavascriptInterface public void toggleVideo(){runOnUiThread(()->{if(engine!=null){if(engine.getPlayWhenReady())engine.pause();else{if(engine.getPlaybackState()==Player.STATE_ENDED)engine.seekTo(0);engine.play();}emitState();}});}
        @JavascriptInterface public void seekVideo(long pos){runOnUiThread(()->{if(engine!=null)engine.seekTo(Math.max(0,pos));});}
        @JavascriptInterface public void speedVideo(float speed){runOnUiThread(()->{if(engine!=null&&speed>=.5f&&speed<=2f)engine.setPlaybackSpeed(speed);});}
        @JavascriptInterface public void volumeVideo(float volume){runOnUiThread(()->{if(engine!=null)engine.setVolume(Math.max(0,Math.min(1,volume)));});}
        @JavascriptInterface public void fit(boolean fill){runOnUiThread(()->{if(engine!=null)fitVideo(engine.getVideoSize().width,engine.getVideoSize().height,fill);});}
        @JavascriptInterface public void rotateVideo(boolean landscape){runOnUiThread(()->setRequestedOrientation(landscape?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));}
        @JavascriptInterface public void listDownloads(){runOnUiThread(()->sendDownloads());}
        @JavascriptInterface public void downloadVideo(String title,String url){
            io.execute(()->{try{validated(url);runOnUiThread(()->{try{
                JSONObject reg=downloadRegistry();if(reg.has(url)){js("toast('Ya existe esta descarga')");return;}
                DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
                long id=dm.enqueue(new DownloadManager.Request(Uri.parse(url)).setTitle(title).setMimeType("video/mp4").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalFilesDir(PreviewActivity.this,Environment.DIRECTORY_MOVIES,"bankai-"+java.util.UUID.randomUUID()+".mp4"));
                JSONObject item=new JSONObject();item.put("id",id);item.put("title",title);reg.put(url,item);storage.edit().putString("downloadRegistry",reg.toString()).apply();js("toast('Descarga iniciada')");sendDownloads();
            }catch(Exception e){js("toast('No se pudo descargar')");}});}catch(Exception e){runOnUiThread(()->js("toast('URL inválida')"));}});
        }
        @JavascriptInterface public void playDownload(String key){playRequest.incrementAndGet();runOnUiThread(()->{
            JSONObject o=downloadRegistry().optJSONObject(key);if(o==null)return;DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);Uri u=dm.getUriForDownloadedFile(o.optLong("id",-1));
            if(u==null){js("window.bankaiVideoError('Descarga no disponible')");return;}startVideo(key,o.optString("title"),u.toString(),-1);
        });}
        @JavascriptInterface public void deleteDownload(String key){runOnUiThread(()->{JSONObject reg=downloadRegistry(),o=reg.optJSONObject(key);if(o!=null){((DownloadManager)getSystemService(DOWNLOAD_SERVICE)).remove(o.optLong("id",-1));reg.remove(key);storage.edit().putString("downloadRegistry",reg.toString()).apply();sendDownloads();}});}
        @JavascriptInterface public void fetchRepository(String id,String address){
            if(!id.matches("[0-9]{1,12}"))return;
            io.execute(()->{
                String result="",error="";
                try{
                    HttpsURLConnection c=(HttpsURLConnection)validated(address).openConnection();
                    try{
                        c.setConnectTimeout(8000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
                        c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","BankaiBox/0.7");
                        int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);
                        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                            byte[] buffer=new byte[8192];int n;
                            while((n=in.read(buffer))!=-1){if(out.size()+n>(address.startsWith("https://archive.org/metadata/")?8*1024*1024:4*1024*1024))throw new IOException("Índice demasiado grande");out.write(buffer,0,n);}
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
    @Override protected void onStop(){if(engine!=null){saveVideo();engine.pause();}super.onStop();}
    @Override protected void onDestroy(){playRequest.incrementAndGet();handler.removeCallbacks(pulse);releaseVideo();if(cache!=null){cache.release();cache=null;}io.shutdownNow();if(web!=null){web.removeJavascriptInterface("BankaiNative");web.destroy();web=null;}super.onDestroy();}
}