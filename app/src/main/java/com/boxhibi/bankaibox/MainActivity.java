package com.boxhibi.bankaibox;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import org.json.*;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PICK_VIDEO=11, PICK_CATALOG=12;
    private static final String DEMO="https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4";
    private static final int BG=0xff101016, PANEL=0xff20202b, TEXT=0xfff4f1fa, MUTED=0xffb3adbf, ACCENT=0xffc084fc;
    private final ArrayList<Video> catalog=new ArrayList<>();
    private SharedPreferences prefs;
    private LinearLayout root, results;
    private ExoPlayer player;
    private Video current;
    private boolean playingScreen=false, resume=false, onlyFavorites=false;
    private String query="";
    private final ExecutorService network=Executors.newFixedThreadPool(2);
    private long screenToken=0;
    private boolean browsing=false;
    private static final String ARCHIVE="https://archive.org";
    private static final class Video {
        final String title,url,description;
        final boolean downloadable;
        Video(String t,String u,String d,boolean dl){title=t;url=u;description=d;downloadable=dl;}
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("bankai",MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        try{readCatalog(prefs.getString("catalog","{\"items\":[]}"),false);}catch(Exception ignored){}
        home();
        if(catalog.isEmpty())browseArchive();
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button button(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));b.setOnClickListener(v->run.run());return b;}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void home(){
        screenToken++;browsing=false;release();playingScreen=false;current=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(12),dp(18),dp(12));setContentView(root);
        TextView brand=text("BANKAI BOX",28,ACCENT);brand.setTypeface(null,Typeface.BOLD);add(root,brand);
        add(root,text("Tu cine, a tu manera",14,MUTED));
        add(root,button("Explorar películas · Internet Archive",this::browseArchive));
        add(root,button("Cargar catálogo por URL",this::remoteCatalogDialog));
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setHint("Buscar en biblioteca");search.setText(query);add(root,search);
        LinearLayout actions=new LinearLayout(this);
        actions.addView(button("Abrir archivo",()->pick("video/*",PICK_VIDEO)),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(button("Abrir enlace",this::direct),new LinearLayout.LayoutParams(0,-2,1));add(root,actions);
        LinearLayout second=new LinearLayout(this);
        second.addView(button("Importar catálogo",()->pick("application/json",PICK_CATALOG)),new LinearLayout.LayoutParams(0,-2,1));
        second.addView(button(onlyFavorites?"Ver todos":"Favoritos",()->{onlyFavorites=!onlyFavorites;home();}),new LinearLayout.LayoutParams(0,-2,1));add(root,second);
        LinearLayout sourcesRow=new LinearLayout(this);
        sourcesRow.addView(button("Mis fuentes",this::sources),new LinearLayout.LayoutParams(0,-2,1));
        sourcesRow.addView(button("Descargas",this::downloads),new LinearLayout.LayoutParams(0,-2,1));add(root,sourcesRow);
        ScrollView scroll=new ScrollView(this);results=column();scroll.addView(results);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString();render();}public void afterTextChanged(Editable e){}});
        render();
    }
    private void render(){
        results.removeAllViews();add(results,text(onlyFavorites?"Favoritos":"Biblioteca",20,TEXT));
        int count=0;
        for(Video v:catalog){
            if(onlyFavorites&&!prefs.getBoolean("fav:"+v.url,false))continue;
            if(!(v.title+" "+v.description).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))continue;
            count++;
            LinearLayout card=column();card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setBackground(bg(PANEL));
            TextView title=text(v.title,22,TEXT);title.setTypeface(null,Typeface.BOLD);add(card,title);add(card,text(v.description,14,MUTED));
            long pos=prefs.getLong("pos:"+v.url,0);
            if(pos>0)add(card,text("Continuar · "+(pos/60000)+":"+String.format(Locale.ROOT,"%02d",(pos/1000)%60),13,ACCENT));
            add(card,button("▶ Reproducir",()->play(v)));
            add(card,button(prefs.getBoolean("fav:"+v.url,false)?"Quitar favorito":"Añadir favorito",()->{prefs.edit().putBoolean("fav:"+v.url,!prefs.getBoolean("fav:"+v.url,false)).apply();render();}));
            if(v.downloadable)add(card,button("Descargar",()->download(v)));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(10);results.addView(card,p);
        }
        if(count==0)add(results,text(query.isEmpty()?"Tu biblioteca está vacía. Añade tus fuentes o importa un catálogo.":"No se encontraron títulos.",16,MUTED));
    }
    private JSONArray sourceList(){
        try{return new JSONArray(prefs.getString("sources","[]"));}catch(JSONException e){return new JSONArray();}
    }
    private void saveSources(JSONArray a){prefs.edit().putString("sources",a.toString()).apply();}
    private void sources(){
        JSONArray a=sourceList();
        LinearLayout body=column();body.setPadding(dp(16),dp(6),dp(16),dp(6));
        add(body,text("Guarda catálogos JSON de proveedores compatibles o enlaces directos de video. Todo se abre dentro de Bankai Box.",14,MUTED));
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Mis fuentes").setView(scroll).setNegativeButton("Cerrar",null).setPositiveButton("Añadir fuente",(d,w)->editSource(-1)).create();
        for(int i=0;i<a.length();i++){
            JSONObject item=a.optJSONObject(i);if(item==null)continue;
            final int index=i;String name=item.optString("name"),url=item.optString("url");boolean directVideo=item.optBoolean("direct");
            add(body,text(name,18,TEXT));add(body,text(url,12,MUTED));
            LinearLayout buttons=new LinearLayout(this);
            buttons.addView(button("Abrir",()->{dialog.dismiss();if(directVideo){play(new Video(name,url,"Fuente personal",false));}else{loadRemoteCatalog(url);}}),new LinearLayout.LayoutParams(0,-2,1));
            buttons.addView(button("Editar",()->{dialog.dismiss();editSource(index);}),new LinearLayout.LayoutParams(0,-2,1));
            buttons.addView(button("Eliminar",()->{dialog.dismiss();new AlertDialog.Builder(this).setTitle("Eliminar "+name+"?").setNegativeButton("Cancelar",(d,w)->sources()).setPositiveButton("Eliminar",(d,w)->{JSONArray list=sourceList();list.remove(index);saveSources(list);sources();}).show();}),new LinearLayout.LayoutParams(0,-2,1));add(body,buttons);
        }
        if(a.length()==0)add(body,text("Todavía no hay fuentes.",16,TEXT));
        dialog.show();
    }
    private void editSource(int index){
        JSONArray a=sourceList();JSONObject existing=index>=0?a.optJSONObject(index):null;
        LinearLayout fields=column();fields.setPadding(dp(20),dp(8),dp(20),dp(8));
        EditText name=new EditText(this);name.setSingleLine();name.setHint("Nombre de la fuente");add(fields,name);
        EditText url=new EditText(this);url.setSingleLine();url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);url.setHint("https://...");add(fields,url);
        CheckBox directVideo=new CheckBox(this);directVideo.setText("Es un enlace directo de video (MP4, HLS o DASH). Si no, debe ser un catálogo JSON.");add(fields,directVideo);
        if(existing!=null){name.setText(existing.optString("name"));url.setText(existing.optString("url"));directVideo.setChecked(existing.optBoolean("direct"));}
        AlertDialog d=new AlertDialog.Builder(this).setTitle(index<0?"Añadir fuente":"Editar fuente").setView(fields).setNegativeButton("Cancelar",(x,w)->sources()).setPositiveButton("Guardar",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String n=name.getText().toString().trim(),u=url.getText().toString().trim();
            if(n.isEmpty()){name.setError("Escribe un nombre");return;}
            if(!validHttps(u)){url.setError("Introduce una URL HTTPS válida");return;}
            try{JSONObject item=new JSONObject();item.put("name",n);item.put("url",u);item.put("direct",directVideo.isChecked());if(index<0)a.put(item);else a.put(index,item);saveSources(a);d.dismiss();sources();}catch(JSONException e){toast("No se pudo guardar la fuente");}
        }));d.show();
    }
    private JSONObject fetchJson(String address,int limit)throws Exception{
        if(!validHttps(address))throw new IOException("Se requiere HTTPS");
        HttpsURLConnection connection=(HttpsURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(12000);connection.setReadTimeout(20000);connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept","application/json");connection.setRequestProperty("User-Agent","BankaiBox/0.1 (Android; https://github.com/Box-Hibi/Bankai-Box)");
        try{
            int code=connection.getResponseCode();
            if(code!=200)throw new IOException("HTTP "+code);
            try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] bytes=new byte[8192];int n;
                while((n=in.read(bytes))!=-1){if(out.size()+n>limit)throw new IOException("Respuesta demasiado grande");out.write(bytes,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        }finally{connection.disconnect();}
    }
    private boolean visible(long token){return token==screenToken&&!isFinishing()&&!isDestroyed();}
    private void remoteCatalogDialog(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("https://proveedor/catalog.json");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Catálogo remoto").setMessage("Introduce un endpoint JSON compatible; no una página HTML.").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Cargar",(d,w)->loadRemoteCatalog(input.getText().toString().trim())).show();
    }
    private void loadRemoteCatalog(String url){
        if(!validHttps(url)){toast("URL HTTPS inválida");return;}
        final long token=++screenToken;
        ProgressDialog progress=ProgressDialog.show(this,"Proveedor","Cargando catálogo…",true,true,dialog->{screenToken++;});
        network.execute(()->{
            try{
                JSONObject data=fetchJson(url,1024*1024);
                runOnUiThread(()->{if(!visible(token))return;progress.dismiss();try{readCatalog(data.toString(),true);home();toast("Catálogo actualizado");}catch(Exception e){toast("Formato de catálogo incompatible");}});
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){progress.dismiss();toast("No se pudo cargar el catálogo: "+e.getMessage());}});}
        });
    }
    private void browseArchive(){
        release();playingScreen=false;browsing=true;current=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(10),dp(16),dp(10));setContentView(root);
        add(root,button("‹ Biblioteca",this::home));add(root,text("Explorar películas",25,ACCENT));
        add(root,text("Internet Archive · obras con licencia abierta o de dominio público",13,MUTED));
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint("Buscar título");field.setTextColor(TEXT);field.setHintTextColor(MUTED);field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);add(root,field);
        ScrollView scroll=new ScrollView(this);LinearLayout remote=column();scroll.addView(remote);
        add(root,button("Buscar",()->searchArchive(field.getText().toString(),remote)));
        field.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){searchArchive(field.getText().toString(),remote);return true;}return false;});
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        searchArchive("",remote);
    }
    private void searchArchive(String queryText,LinearLayout target){
        long token=++screenToken;
        target.removeAllViews();add(target,text("Cargando películas…",16,MUTED));
        String q="mediatype:movies AND collection:feature_films AND (licenseurl:http*publicdomain* OR licenseurl:http*creativecommons*)";
        String clean=queryText.trim().replaceAll("[^\\p{L}\\p{N} .'-]"," ").trim();
        if(!clean.isEmpty())q+=" AND title:\""+clean+"\"";
        String address=ARCHIVE+"/advancedsearch.php?q="+Uri.encode(q)+"&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&rows=30&page=1&sort%5B%5D=downloads+desc&output=json";
        network.execute(()->{
            try{
                JSONArray docs=fetchJson(address,1024*1024).getJSONObject("response").getJSONArray("docs");
                runOnUiThread(()->{
                    if(!visible(token))return;target.removeAllViews();
                    if(docs.length()==0)add(target,text("No se encontraron películas con licencia abierta.",16,MUTED));
                    for(int i=0;i<docs.length();i++){
                        JSONObject item=docs.optJSONObject(i);if(item==null)continue;
                        String id=item.optString("identifier"),title=item.optString("title",id),year=item.optString("year","");
                        if(!id.matches("[A-Za-z0-9._-]+"))continue;
                        LinearLayout card=column();card.setPadding(dp(10),dp(8),dp(10),dp(8));card.setBackground(bg(PANEL));
                        add(card,text(title,19,TEXT));add(card,text(year.isEmpty()?"Internet Archive":year+" · Internet Archive",13,MUTED));
                        add(card,button("▶ Reproducir",()->resolveArchive(id,title)));
                        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(8);target.addView(card,p);
                    }
                });
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){target.removeAllViews();add(target,text("Error al consultar Internet Archive: "+e.getMessage(),16,MUTED));add(target,button("Reintentar",()->searchArchive(queryText,target)));}});}
        });
    }
    private static boolean openLicense(String license){
        Uri u=Uri.parse(license);String host=u.getHost(),path=u.getPath();
        return ("creativecommons.org".equalsIgnoreCase(host)||"www.creativecommons.org".equalsIgnoreCase(host))&&path!=null&&(path.startsWith("/licenses/")||path.startsWith("/publicdomain/"));
    }
    private void resolveArchive(String id,String title){
        final long token=++screenToken;
        ProgressDialog progress=ProgressDialog.show(this,"Reproductor","Buscando archivo de video…",true,true,d->{screenToken++;});
        network.execute(()->{
            try{
                JSONObject data=fetchJson(ARCHIVE+"/metadata/"+Uri.encode(id),8*1024*1024);
                JSONObject metadata=data.getJSONObject("metadata");
                if(!openLicense(metadata.optString("licenseurl")))throw new IOException("No se pudo confirmar la licencia de esta obra");
                if("true".equalsIgnoreCase(metadata.optString("access-restricted-item")))throw new IOException("Acceso restringido");
                JSONArray files=data.getJSONArray("files");String best=null;long bestSize=0;
                for(int i=0;i<files.length();i++){
                    JSONObject file=files.optJSONObject(i);if(file==null)continue;
                    String name=file.optString("name");
                    if(!name.toLowerCase(Locale.ROOT).endsWith(".mp4")||"true".equalsIgnoreCase(file.optString("private"))||name.toLowerCase(Locale.ROOT).contains("sample"))continue;
                    long size=file.optLong("size",0);if(best==null||size>bestSize){best=name;bestSize=size;}
                }
                if(best==null)throw new IOException("Esta obra no tiene MP4 disponible");
                String url=ARCHIVE+"/download/"+Uri.encode(id)+"/"+Uri.encode(best,"/");
                String credit=metadata.optString("creator","Internet Archive")+" · "+metadata.optString("licenseurl");
                runOnUiThread(()->{if(visible(token)){progress.dismiss();play(new Video(title,url,credit,true));}});
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){progress.dismiss();toast(e.getMessage());}});}
        });
    }
    private void pick(String type,int code){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType(type);i.addCategory(Intent.CATEGORY_OPENABLE);try{startActivityForResult(i,code);}catch(Exception e){toast("No hay selector disponible");}}
    private void direct(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("https://…/video.mp4");input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Abrir video autorizado").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Reproducir",(d,w)->{
            String url=input.getText().toString().trim();if(!validHttps(url)){toast("Se requiere un enlace HTTPS directo");return;}
            play(new Video("Video externo",url,"Enlace directo",false));
        }).show();
    }
    private static boolean validHttps(String url){Uri u=Uri.parse(url);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null;}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==PICK_VIDEO){
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            play(new Video("Archivo local",uri.toString(),"Dispositivo",false));
        }else if(request==PICK_CATALOG){
            try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("Archivo no disponible");
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>1024*1024)throw new IOException("Catálogo demasiado grande");out.write(b,0,n);}
                readCatalog(out.toString("UTF-8"),true);home();toast("Catálogo importado");
            }catch(Exception e){toast("Catálogo inválido: "+e.getMessage());}
        }
    }
    private void readCatalog(String json,boolean save)throws JSONException{
        JSONArray items=new JSONObject(json).getJSONArray("items");ArrayList<Video> imported=new ArrayList<>();
        if(items.length()>1000)throw new JSONException("Máximo 1000 elementos");
        for(int i=0;i<items.length();i++){JSONObject o=items.getJSONObject(i);String t=o.getString("title").trim(),u=o.getString("url").trim();
            if(t.isEmpty()||!validHttps(u))throw new JSONException("Título o URL inválidos");
            imported.add(new Video(t,u,o.optString("description","Catálogo importado"),DEMO.equals(u)));
        }
        if(save){catalog.clear();prefs.edit().putString("catalog",json).apply();}
        catalog.addAll(imported);
    }
    private void play(Video v){
        screenToken++;browsing=false;release();current=v;playingScreen=true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(Color.BLACK);setContentView(root);
        add(root,button("‹ Biblioteca",this::home));
        TextView heading=text(v.title,20,TEXT);heading.setPadding(dp(12),dp(8),dp(12),dp(8));add(root,heading);
        add(root,text(v.description,12,MUTED));
        if(v.downloadable)add(root,button("Descargar película",()->download(v)));
        PlayerView view=new PlayerView(this);root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        player=new ExoPlayer.Builder(this).build();view.setPlayer(player);
        player.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException error){toast("Error de reproducción: "+error.getErrorCodeName());}
            @Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_ENDED&&current!=null)prefs.edit().remove("pos:"+current.url).apply();}
        });
        player.setMediaItem(MediaItem.fromUri(v.url));player.prepare();player.seekTo(prefs.getLong("pos:"+v.url,0));player.play();
    }
    private void savePosition(){
        if(player!=null&&current!=null){
            long pos=player.getPlaybackState()==Player.STATE_ENDED?0:Math.max(0,player.getCurrentPosition());
            prefs.edit().putLong("pos:"+current.url,pos).apply();
        }
    }
    private void release(){if(player!=null){savePosition();player.release();player=null;}resume=false;}
    private JSONObject downloadRegistry(){
        try{return new JSONObject(prefs.getString("downloadRegistry","{}"));}catch(JSONException e){return new JSONObject();}
    }
    private void saveDownloads(JSONObject data){prefs.edit().putString("downloadRegistry",data.toString()).apply();}
    private void download(Video v){
        if(!v.downloadable)return;
        try{
            DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
            JSONObject list=downloadRegistry();
            if(list.has(v.url)){toast("Ya existe una descarga; revísala en Descargas");return;}
            DownloadManager.Request req=new DownloadManager.Request(Uri.parse(v.url)).setTitle(v.title).setMimeType("video/mp4").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(this,Environment.DIRECTORY_MOVIES,"bankai-"+UUID.randomUUID()+".mp4");
            long id=dm.enqueue(req);
            JSONObject item=new JSONObject();item.put("title",v.title);item.put("id",id);item.put("description",v.description);list.put(v.url,item);saveDownloads(list);toast("Descarga iniciada");
        }catch(Exception e){toast("No se pudo descargar: "+e.getMessage());}
    }
    private void downloads(){
        JSONObject registry=downloadRegistry();ArrayList<String> keys=new ArrayList<>(),titles=new ArrayList<>();
        Iterator<String> iterator=registry.keys();
        while(iterator.hasNext()){String key=iterator.next();JSONObject item=registry.optJSONObject(key);if(item!=null){keys.add(key);titles.add(item.optString("title","Video"));}}
        long old=prefs.getLong("download:"+DEMO,-1);
        if(old>=0&&!registry.has(DEMO)){try{JSONObject item=new JSONObject();item.put("title","Big Buck Bunny");item.put("id",old);item.put("description","Blender Foundation · CC BY 3.0");registry.put(DEMO,item);saveDownloads(registry);prefs.edit().remove("download:"+DEMO).apply();keys.add(DEMO);titles.add("Big Buck Bunny");}catch(JSONException ignored){}}
        if(keys.isEmpty()){toast("No hay descargas");return;}
        new AlertDialog.Builder(this).setTitle("Descargas").setItems(titles.toArray(new String[0]),(d,w)->downloadDetails(keys.get(w))).setNegativeButton("Cerrar",null).show();
    }
    private void downloadDetails(String key){
        JSONObject registry=downloadRegistry(),item=registry.optJSONObject(key);if(item==null)return;
        String title=item.optString("title","Video"),description=item.optString("description","Descarga local");long id=item.optLong("id",-1);
        DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
        String message="No disponible";boolean complete=false;
        try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
            if(c!=null&&c.moveToFirst()){
                int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));complete=status==DownloadManager.STATUS_SUCCESSFUL;
                long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                message=complete?"Completada":status==DownloadManager.STATUS_FAILED?"Fallida":total>0?(done*100/total)+" %":"En espera / descargando";
            }
        }catch(Exception ignored){}
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Volver",(d,w)->downloads()).setNeutralButton("Eliminar",(d,w)->{dm.remove(id);registry.remove(key);saveDownloads(registry);downloads();});
        if(complete)dialog.setPositiveButton("Ver offline",(d,w)->{Uri uri=dm.getUriForDownloadedFile(id);if(uri!=null)play(new Video(title,uri.toString(),description,false));else toast("Archivo no disponible");});
        else dialog.setPositiveButton("Actualizar",(d,w)->downloadDetails(key));
        dialog.show();
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onStop(){if(player!=null){savePosition();resume=player.getPlayWhenReady();player.pause();}super.onStop();}
    @Override protected void onStart(){super.onStart();if(player!=null&&resume){player.play();resume=false;}}
    @Override protected void onDestroy(){screenToken++;network.shutdownNow();release();super.onDestroy();}
    @Override public void onBackPressed(){if(playingScreen||browsing)home();else super.onBackPressed();}
}
