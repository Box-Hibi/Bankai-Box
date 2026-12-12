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
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.PlayerView;
import org.json.*;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.*;

@UnstableApi
public class MainActivity extends Activity {
    private static SimpleCache streamCache;
    private final Map<String,List<String>> alternatives=new HashMap<>();
    private int retryCount=0;
    private String activePage="home";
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
        String url=getIntent().getStringExtra("catalogUrl"), name=getIntent().getStringExtra("catalogName");
        String id=getIntent().getStringExtra("archiveId"), title=getIntent().getStringExtra("archiveTitle");
        if(id!=null&&id.matches("[A-Za-z0-9._-]{1,200}"))resolveArchive(id,title==null?id:title);
        else if(getIntent().getBooleanExtra("showDownloads",false))downloads();
        else if(url!=null&&validHttps(url))browseExternal(name==null?"Catálogo":name,url);
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button button(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));b.setOnClickListener(v->run.run());return b;}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void page(String title,String selected){
        screenToken++;browsing=true;release();playingScreen=false;current=null;activePage=selected;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(12),dp(16),dp(6));setContentView(root);
        TextView brand=text(title,26,ACCENT);brand.setTypeface(null,Typeface.BOLD);add(root,brand);
    }
    private void navigation(){
        LinearLayout nav=new LinearLayout(this);nav.setPadding(0,dp(8),0,0);
        String[] names={"Inicio","Explorar","Biblioteca","Más"},ids={"home","explore","library","more"};
        Runnable[] actions={this::home,this::explore,()->library(false),this::more};
        for(int i=0;i<names.length;i++){
            Button item=button(names[i],actions[i]);item.setTextSize(12);item.setPadding(dp(2),0,dp(2),0);
            if(ids[i].equals(activePage))item.setTextColor(ACCENT);
            nav.addView(item,new LinearLayout.LayoutParams(0,dp(54),1));
        }add(root,nav);
    }
    private LinearLayout scrollBody(){
        ScrollView scroll=new ScrollView(this);LinearLayout body=column();scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));return body;
    }
    private void tile(LinearLayout body,String title,String description,String action,Runnable run){
        LinearLayout card=column();card.setBackground(bg(PANEL));card.setPadding(dp(14),dp(12),dp(14),dp(10));
        TextView heading=text(title,20,TEXT);heading.setTypeface(null,Typeface.BOLD);add(card,heading);add(card,text(description,13,MUTED));add(card,button(action,run));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(12);body.addView(card,p);
    }
    private boolean installed(String id){return prefs.getBoolean("extension:"+id,true);}
    private void home(){
        page("BANKAI BOX","home");
        add(root,text("Películas y animación · Streaming",14,MUTED));
        LinearLayout body=scrollBody();
        if(installed("archive"))tile(body,"Películas","Catálogo de cine abierto","Explorar",this::browseArchive);
        if(installed("blender"))tile(body,"Animación y cortometrajes","Blender Open Movies · 5 títulos","Ver catálogo",this::browseBlender);
        if(!catalog.isEmpty())tile(body,"Tu biblioteca",catalog.size()+" títulos guardados","Abrir",()->library(false));
        if(!installed("archive")&&!installed("blender"))tile(body,"Elige tus proveedores","Instala una extensión para comenzar","Explorar",this::explore);
        navigation();
    }
    private void library(boolean favorites){
        page("Biblioteca","library");onlyFavorites=favorites;
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setHint("Buscar en biblioteca");search.setText(query);add(root,search);
        add(root,button(onlyFavorites?"Ver todos":"Favoritos",()->library(!onlyFavorites)));
        results=scrollBody();search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString();render();}public void afterTextChanged(Editable e){}});render();navigation();
    }
    private void more(){
        page("Más","more");LinearLayout body=scrollBody();
        add(body,button("Descargas",this::downloads));add(body,button("Abrir archivo local",()->pick("video/*",PICK_VIDEO)));
        add(body,button("Importar catálogo JSON",()->pick("application/json",PICK_CATALOG)));add(body,button("Mis fuentes personalizadas",this::sources));navigation();
    }
    private void explore(){exploreTab(false);}
    private void exploreTab(boolean extensions){
        page("Explorar","explore");LinearLayout tabs=new LinearLayout(this);
        tabs.addView(button("Fuentes",()->exploreTab(false)),new LinearLayout.LayoutParams(0,-2,1));
        tabs.addView(button("Extensiones",()->exploreTab(true)),new LinearLayout.LayoutParams(0,-2,1));add(root,tabs);
        EditText filter=new EditText(this);filter.setSingleLine(true);filter.setHint(extensions?"Buscar extensiones":"Buscar fuentes");filter.setTextColor(TEXT);filter.setHintTextColor(MUTED);add(root,filter);
        LinearLayout body=scrollBody();
        Runnable draw=()->{
            body.removeAllViews();String term=filter.getText().toString().toLowerCase(Locale.ROOT).trim();
            String[] ids={"archive","blender"},names={"Internet Archive","Blender Open Movies"},desc={"Películas · Catálogo remoto","Animación · Películas abiertas"};
            Runnable[] open={this::browseArchive,this::browseBlender};
            for(int i=0;i<ids.length;i++){
                final int j=i;boolean enabled=installed(ids[i]);
                if(!(names[i]+" "+desc[i]).toLowerCase(Locale.ROOT).contains(term)||(!extensions&&!enabled))continue;
                if(extensions)tile(body,names[i],desc[i]+(enabled?" · Instalada":" · Disponible"),enabled?"Desinstalar":"Instalar",()->{prefs.edit().putBoolean("extension:"+ids[j],!installed(ids[j])).apply();exploreTab(true);});
                else tile(body,names[i],desc[i],"Abrir",open[i]);
            }
            JSONArray remote=extensionIndex();
            for(int i=0;i<remote.length();i++){
                JSONObject item=remote.optJSONObject(i);if(item==null)continue;
                String key=item.optString("key"),name=item.optString("name"),description=item.optString("description"),url=item.optString("catalog");
                boolean enabled=prefs.getBoolean("remoteExtension:"+key,false);
                if(!(name+" "+description).toLowerCase(Locale.ROOT).contains(term)||(!extensions&&!enabled))continue;
                if(extensions)tile(body,name,description+(enabled?" · Instalada":" · Disponible"),enabled?"Desinstalar":"Instalar",()->{
                    prefs.edit().putBoolean("remoteExtension:"+key,!prefs.getBoolean("remoteExtension:"+key,false)).apply();exploreTab(true);
                });
                else tile(body,name,description,"Explorar",()->browseExternal(name,url));
            }
            if(extensions&&term.isEmpty()){
                add(body,button("Añadir repositorio de extensiones",this::repositoryDialog));
                add(body,button("Actualizar repositorios",this::refreshRepositories));
            }
            if(!extensions){
                JSONArray list=sourceList();for(int i=0;i<list.length();i++){JSONObject item=list.optJSONObject(i);if(item==null)continue;String name=item.optString("name"),url=item.optString("url");boolean direct=item.optBoolean("direct");if(!name.toLowerCase(Locale.ROOT).contains(term))continue;
                    tile(body,name,direct?"Video directo":"Catálogo JSON","Abrir",()->{if(direct)play(new Video(name,url,"Fuente personal",false));else loadRemoteCatalog(url);});
                }
                if(term.isEmpty())add(body,button("Gestionar fuentes",this::sources));
            }else if(term.isEmpty())add(body,button("Añadir proveedor JSON",()->editSource(-1)));
            if(body.getChildCount()==0)add(body,text("Sin resultados",15,MUTED));
        };
        filter.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){draw.run();}public void afterTextChanged(Editable e){}});draw.run();navigation();
    }
    private JSONArray extensionIndex(){
        try{return new JSONArray(prefs.getString("extensionIndex","[]"));}catch(JSONException e){return new JSONArray();}
    }
    private JSONArray repositoryList(){
        try{return new JSONArray(prefs.getString("extensionRepositories","[]"));}catch(JSONException e){return new JSONArray();}
    }
    private void repositoryDialog(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("https://.../extensions.json");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Añadir repositorio").setMessage("Introduce un índice HTTPS de extensiones Bankai Box. Solo se instalan descripciones JSON de catálogos compatibles; no se ejecuta código remoto.").setView(input).setNegativeButton("Cancelar",null).setPositiveButton("Añadir",(d,w)->importRepository(input.getText().toString().trim(),false)).show();
    }
    private void refreshRepositories(){
        JSONArray repos=repositoryList();if(repos.length()==0){toast("No hay repositorios añadidos");return;}
        String[] labels=new String[repos.length()];for(int i=0;i<labels.length;i++)labels[i]=repos.optString(i);
        new AlertDialog.Builder(this).setTitle("Repositorios").setItems(labels,(d,w)->new AlertDialog.Builder(this).setTitle(labels[w]).setPositiveButton("Actualizar",(a,b)->importRepository(labels[w],true)).setNeutralButton("Eliminar",(a,b)->removeRepository(labels[w])).setNegativeButton("Cancelar",null).show()).setNegativeButton("Cerrar",null).show();
    }
    private void removeRepository(String url){
        JSONArray repos=repositoryList(),index=extensionIndex(),nextRepos=new JSONArray(),nextIndex=new JSONArray();
        for(int i=0;i<repos.length();i++)if(!url.equals(repos.optString(i)))nextRepos.put(repos.optString(i));
        SharedPreferences.Editor editor=prefs.edit();
        for(int i=0;i<index.length();i++){JSONObject item=index.optJSONObject(i);if(item==null)continue;if(url.equals(item.optString("repository")))editor.remove("remoteExtension:"+item.optString("key"));else nextIndex.put(item);}
        editor.putString("extensionRepositories",nextRepos.toString()).putString("extensionIndex",nextIndex.toString()).apply();exploreTab(true);
    }
    private void importRepository(String url,boolean update){
        if(!validHttps(url)){toast("URL HTTPS inválida");return;}
        long token=++screenToken;
        ProgressDialog progress=ProgressDialog.show(this,"Extensiones","Consultando repositorio…",true,true,d->{screenToken++;});
        network.execute(()->{
            try{
                JSONObject doc=fetchJson(url,1024*1024);
                if(doc.optInt("schemaVersion")!=1)throw new IOException("Formato de repositorio incompatible");
                JSONArray entries=doc.getJSONArray("extensions"),validated=new JSONArray();HashSet<String> ids=new HashSet<>();
                if(entries.length()>500)throw new IOException("Máximo 500 extensiones por repositorio");
                for(int i=0;i<entries.length();i++){
                    JSONObject e=entries.getJSONObject(i);String id=e.getString("id"),name=e.getString("name").trim(),catalogUrl=e.getString("catalog");
                    if(!id.matches("[A-Za-z0-9._-]{1,80}")||!ids.add(id)||name.isEmpty()||!validHttps(catalogUrl))throw new IOException("Extensión inválida");
                    JSONObject item=new JSONObject();item.put("key",url+"#"+id);item.put("name",name);item.put("description",e.optString("description","Catálogo externo"));item.put("catalog",catalogUrl);item.put("repository",url);validated.put(item);
                }
                runOnUiThread(()->{if(!visible(token))return;progress.dismiss();
                    JSONArray old=extensionIndex(),next=new JSONArray(),repos=repositoryList();boolean exists=false;
                    for(int i=0;i<repos.length();i++)if(url.equals(repos.optString(i)))exists=true;
                    if(!exists)repos.put(url);
                    for(int i=0;i<old.length();i++){JSONObject e=old.optJSONObject(i);if(e!=null&&!url.equals(e.optString("repository")))next.put(e);}
                    for(int i=0;i<validated.length();i++)next.put(validated.optJSONObject(i));
                    prefs.edit().putString("extensionIndex",next.toString()).putString("extensionRepositories",repos.toString()).apply();
                    exploreTab(true);toast(validated.length()+" extensiones disponibles");
                });
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){progress.dismiss();toast("Repositorio incompatible o inaccesible: "+e.getMessage());}});}
        });
    }
    private void browseExternal(String name,String url){
        page(name,"explore");
        EditText filter=new EditText(this);filter.setSingleLine(true);filter.setHint("Buscar películas, series o anime");filter.setTextColor(TEXT);filter.setHintTextColor(MUTED);add(root,filter);
        LinearLayout body=scrollBody();add(body,text("Cargando catálogo…",16,MUTED));navigation();
        long token=++screenToken;
        network.execute(()->{
            try{
                JSONArray items=fetchJson(url,8*1024*1024).getJSONArray("items");ArrayList<Video> videos=new ArrayList<>();
                if(items.length()>10000)throw new IOException("Catálogo demasiado grande");
                for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null)continue;
                    String title=item.optString("title"),video=item.optString("url"),desc=item.optString("description","");
                    if(!title.isEmpty()&&validHttps(video))videos.add(new Video(title,video,desc,false));
                }
                runOnUiThread(()->{
                    if(!visible(token))return;
                    Runnable draw=()->{body.removeAllViews();String term=filter.getText().toString().toLowerCase(Locale.ROOT).trim();int count=0;
                        for(Video v:videos){if(!(v.title+" "+v.description).toLowerCase(Locale.ROOT).contains(term))continue;if(count++>=100){add(body,text("Refina la búsqueda para ver más resultados.",13,MUTED));break;}tile(body,v.title,v.description,"Reproducir",()->play(v));}
                        if(count==0)add(body,text("No se encontraron títulos.",15,MUTED));
                    };
                    filter.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){draw.run();}public void afterTextChanged(Editable e){}});draw.run();
                });
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){body.removeAllViews();add(body,text("No se pudo cargar el catálogo: "+e.getMessage(),15,MUTED));add(body,button("Reintentar",()->browseExternal(name,url)));}});}
        });
    }
    private void browseBlender(){
        page("Animación y cortometrajes","explore");LinearLayout body=scrollBody();
        String base="https://upload.wikimedia.org/wikipedia/commons/transcoded/";
        String[][] films={
            {"Sintel",base+"f/f1/Sintel_movie_4K.webm/Sintel_movie_4K.webm.720p.vp9.webm","2010 · Fantasía · CC BY 3.0"},
            {"Spring",base+"a/a5/Spring_-_Blender_Open_Movie.webm/Spring_-_Blender_Open_Movie.webm.720p.vp9.webm","2019 · Fantasía · CC BY 4.0"},
            {"Tears of Steel","https://download.blender.org/demo/movies/ToS/tears_of_steel_720p.mov","2012 · Ciencia ficción · CC BY 3.0"},
            {"Elephants Dream","https://download.blender.org/ED/elephantsdream-720-h264-st-aac.mov","2006 · Fantasía · CC BY 2.5"},
            {"Big Buck Bunny",DEMO,"2008 · Comedia · CC BY 3.0"}};
        for(String[] film:films)tile(body,film[0],film[2],"Reproducir",()->play(new Video(film[0],film[1],"Blender Foundation · "+film[2],true)));
        navigation();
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
            try{JSONObject item=new JSONObject();item.put("name",n);item.put("url",u);item.put("direct",directVideo.isChecked());if(index<0)a.put(item);else a.put(index,item);saveSources(a);d.dismiss();exploreTab(false);}catch(JSONException e){toast("No se pudo guardar la fuente");}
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
                runOnUiThread(()->{if(!visible(token))return;progress.dismiss();try{readCatalog(data.toString(),true);library(false);toast("Catálogo actualizado");}catch(Exception e){toast("Formato de catálogo incompatible");}});
            }catch(Exception e){runOnUiThread(()->{if(visible(token)){progress.dismiss();toast("No se pudo cargar el catálogo: "+e.getMessage());}});}
        });
    }
    private void browseArchive(){
        page("Películas","explore");
        add(root,text("Internet Archive · obras con licencia abierta o de dominio público",13,MUTED));
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint("Buscar título");field.setTextColor(TEXT);field.setHintTextColor(MUTED);field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);add(root,field);
        ScrollView scroll=new ScrollView(this);LinearLayout remote=column();scroll.addView(remote);
        add(root,button("Buscar",()->searchArchive(field.getText().toString(),remote)));
        field.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){searchArchive(field.getText().toString(),remote);return true;}return false;});
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        navigation();searchArchive("",remote);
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
                JSONArray files=data.getJSONArray("files");ArrayList<JSONObject> candidates=new ArrayList<>();
                for(int i=0;i<files.length();i++){
                    JSONObject file=files.optJSONObject(i);if(file==null)continue;
                    String name=file.optString("name").toLowerCase(Locale.ROOT);
                    if(!name.endsWith(".mp4")||"true".equalsIgnoreCase(file.optString("private"))||name.contains("sample")||name.contains("trailer")||name.contains("preview"))continue;
                    candidates.add(file);
                }
                candidates.sort(Comparator.comparingInt((JSONObject file)->{
                    String name=file.optString("name").toLowerCase(Locale.ROOT),format=file.optString("format").toLowerCase(Locale.ROOT);
                    if(name.contains("480p")||name.contains("360p")||format.contains("512kb"))return 0;
                    if(name.contains("720p")||format.contains("h.264")||format.contains("mpeg4"))return 1;
                    return 2;
                }).thenComparingLong(file->{long size=file.optLong("size",0);return size>0?size:Long.MAX_VALUE;}));
                if(candidates.isEmpty())throw new IOException("Esta obra no tiene MP4 disponible");
                ArrayList<String> urls=new ArrayList<>();for(JSONObject candidate:candidates)urls.add(ARCHIVE+"/download/"+Uri.encode(id)+"/"+Uri.encode(candidate.optString("name"),"/"));
                String url=urls.get(0),credit=metadata.optString("creator","Internet Archive")+" · "+metadata.optString("licenseurl");
                runOnUiThread(()->{if(visible(token)){progress.dismiss();alternatives.put(url,urls);play(new Video(title,url,credit,true));}});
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
                readCatalog(out.toString("UTF-8"),true);library(false);toast("Catálogo importado");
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
        screenToken++;browsing=false;release();current=v;playingScreen=true;retryCount=0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(Color.BLACK);setContentView(root);
        add(root,button("‹ Biblioteca",this::home));
        TextView heading=text(v.title,20,TEXT);heading.setPadding(dp(12),dp(8),dp(12),dp(8));add(root,heading);
        add(root,text(v.description,12,MUTED));
        if(v.downloadable)add(root,button("Descargar película",()->download(v)));
        PlayerView view=new PlayerView(this);root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setConnectTimeoutMs(10000).setReadTimeoutMs(20000).setUserAgent("BankaiBox/0.3");
        DefaultDataSource.Factory upstream=new DefaultDataSource.Factory(this,http);
        androidx.media3.datasource.DataSource.Factory dataSource=upstream;
        if(validHttps(v.url)){
            try{
                if(streamCache==null)streamCache=new SimpleCache(new File(getCacheDir(),"stream-v1"),new LeastRecentlyUsedCacheEvictor(192L*1024*1024),new StandaloneDatabaseProvider(getApplicationContext()));
                dataSource=new CacheDataSource.Factory().setCache(streamCache).setUpstreamDataSourceFactory(upstream).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
            }catch(Exception ignored){}
        }
        DefaultLoadControl load=new DefaultLoadControl.Builder().setBufferDurationsMs(15000,45000,1500,3000).build();
        player=new ExoPlayer.Builder(this).setLoadControl(load).setMediaSourceFactory(new DefaultMediaSourceFactory(dataSource)).build();
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);view.setPlayer(player);
        add(root,button("Reintentar reproducción",()->{if(player!=null){player.prepare();player.play();}}));
        player.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException error){
                if(player==null||current==null)return;
                List<String> urls=alternatives.get(v.url);
                if(urls!=null&&retryCount+1<urls.size()&&retryCount<3){
                    long position=Math.max(0,player.getCurrentPosition());String next=urls.get(++retryCount);
                    toast("Probando otra calidad…");player.setMediaItem(MediaItem.fromUri(next),position);player.prepare();player.play();
                }else toast("No se pudo reproducir: "+error.getErrorCodeName()+". Puedes reintentar.");
            }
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
            String ext=Uri.parse(v.url).getLastPathSegment();ext=ext!=null&&ext.endsWith(".webm")?".webm":ext!=null&&ext.endsWith(".mov")?".mov":".mp4";
            req.setMimeType(ext.equals(".webm")?"video/webm":ext.equals(".mov")?"video/quicktime":"video/mp4");req.setDestinationInExternalFilesDir(this,Environment.DIRECTORY_MOVIES,"bankai-"+UUID.randomUUID()+ext);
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
    @Override public void onBackPressed(){if(playingScreen||!"home".equals(activePage))home();else super.onBackPressed();}
}
