package com.boxhibi.bankaibox;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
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
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button button(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));b.setOnClickListener(v->run.run());return b;}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void home(){
        release();playingScreen=false;current=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(12),dp(18),dp(12));setContentView(root);
        TextView brand=text("BANKAI BOX",28,ACCENT);brand.setTypeface(null,Typeface.BOLD);add(root,brand);
        add(root,text("Tu cine, a tu manera  ·  0.1.0",14,MUTED));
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
        add(body,text("Guarda tus páginas favoritas. Los sitios web se abren en el navegador; los videos directos se reproducen en Bankai Box.",14,MUTED));
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Mis fuentes").setView(scroll).setNegativeButton("Cerrar",null).setPositiveButton("Añadir fuente",(d,w)->editSource(-1)).create();
        for(int i=0;i<a.length();i++){
            JSONObject item=a.optJSONObject(i);if(item==null)continue;
            final int index=i;String name=item.optString("name"),url=item.optString("url");boolean directVideo=item.optBoolean("direct");
            add(body,text(name,18,TEXT));add(body,text(url,12,MUTED));
            LinearLayout buttons=new LinearLayout(this);
            buttons.addView(button("Abrir",()->{dialog.dismiss();if(directVideo){play(new Video(name,url,"Fuente personal",false));}else{try{Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(url));intent.addCategory(Intent.CATEGORY_BROWSABLE);startActivity(intent);}catch(Exception e){toast("No se encontró navegador");}}}),new LinearLayout.LayoutParams(0,-2,1));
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
        CheckBox directVideo=new CheckBox(this);directVideo.setText("Es un enlace directo de video (MP4, HLS o DASH)");add(fields,directVideo);
        if(existing!=null){name.setText(existing.optString("name"));url.setText(existing.optString("url"));directVideo.setChecked(existing.optBoolean("direct"));}
        AlertDialog d=new AlertDialog.Builder(this).setTitle(index<0?"Añadir fuente":"Editar fuente").setView(fields).setNegativeButton("Cancelar",(x,w)->sources()).setPositiveButton("Guardar",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String n=name.getText().toString().trim(),u=url.getText().toString().trim();
            if(n.isEmpty()){name.setError("Escribe un nombre");return;}
            if(!validHttps(u)){url.setError("Introduce una URL HTTPS válida");return;}
            try{JSONObject item=new JSONObject();item.put("name",n);item.put("url",u);item.put("direct",directVideo.isChecked());if(index<0)a.put(item);else a.put(index,item);saveSources(a);d.dismiss();sources();}catch(JSONException e){toast("No se pudo guardar la fuente");}
        }));d.show();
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
        release();current=v;playingScreen=true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root=column();root.setBackgroundColor(Color.BLACK);setContentView(root);
        add(root,button("‹ Biblioteca",this::home));
        TextView heading=text(v.title,20,TEXT);heading.setPadding(dp(12),dp(8),dp(12),dp(8));add(root,heading);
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
    private void download(Video v){
        if(!v.downloadable)return;
        try{
            DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);
            long previous=prefs.getLong("download:"+v.url,-1);
            if(previous!=-1){toast("Ya existe una descarga; revísala en Descargas");return;}
            DownloadManager.Request req=new DownloadManager.Request(Uri.parse(v.url)).setTitle(v.title).setMimeType("video/mp4").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(this,Environment.DIRECTORY_MOVIES,"big-buck-bunny-"+System.currentTimeMillis()+".mp4");
            long id=dm.enqueue(req);prefs.edit().putLong("download:"+v.url,id).apply();toast("Descarga iniciada");
        }catch(Exception e){toast("No se pudo descargar: "+e.getMessage());}
    }
    private void downloads(){
        DownloadManager dm=(DownloadManager)getSystemService(DOWNLOAD_SERVICE);long id=prefs.getLong("download:"+DEMO,-1);
        if(id<0){toast("No hay descargas");return;}
        String message="No disponible";boolean complete=false;
        try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
            if(c!=null&&c.moveToFirst()){
                int status=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                complete=status==DownloadManager.STATUS_SUCCESSFUL;
                long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                message=complete?"Completada":status==DownloadManager.STATUS_FAILED?"Fallida":total>0?(done*100/total)+" %":"En espera / descargando";
            }
        }catch(Exception ignored){}
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Big Buck Bunny").setMessage(message).setNegativeButton("Cerrar",null).setNeutralButton("Eliminar",(d,w)->{dm.remove(id);prefs.edit().remove("download:"+DEMO).apply();});
        if(complete)dialog.setPositiveButton("Ver offline",(d,w)->{Uri uri=dm.getUriForDownloadedFile(id);if(uri!=null)play(new Video("Big Buck Bunny",uri.toString(),"Descarga local",false));else toast("Archivo no disponible");});
        dialog.show();
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onStop(){if(player!=null){savePosition();resume=player.getPlayWhenReady();player.pause();}super.onStop();}
    @Override protected void onStart(){super.onStart();if(player!=null&&resume){player.play();resume=false;}}
    @Override protected void onDestroy(){release();super.onDestroy();}
    @Override public void onBackPressed(){if(playingScreen)home();else super.onBackPressed();}
}
