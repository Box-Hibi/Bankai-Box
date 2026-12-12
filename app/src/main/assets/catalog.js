// Actual metadata, not simulated titles. Reuses the visual styles in the supplied HTML.
(() => {
  const rootKey="bankai.real.saved.v1";
  const read=(key,fallback)=>{try{return JSON.parse(localStorage.getItem(key))??fallback}catch(e){return fallback}};
  const write=(key,data)=>{try{localStorage.setItem(key,JSON.stringify(data))}catch(e){toast("No se pudo guardar")}};
  let saved=read(rootKey,[]);if(!Array.isArray(saved))saved=[];
  let entries=[],category="all",search="",generation=0,searchTimer,active="home",detailGeneration=0,heroTimer;
  const dataCache=new Map();
  const make=(tag,cls,txt)=>{const x=document.createElement(tag);if(cls)x.className=cls;if(txt!==undefined)x.textContent=txt;return x};
  const btn=(txt,fn,cls="btn")=>{const x=make("button",cls,txt);x.type="button";x.onclick=fn;return x};
  const clean=x=>String(x??"").replace(/<[^>]*>/g," ").replace(/\s+/g," ").trim().slice(0,5000);
  const imageURL=x=>{try{const u=new URL(x);if(u.protocol==="https:"&&["archive.org","cdn.myanimelist.net","static.tvmaze.com"].some(h=>u.hostname===h||u.hostname.endsWith("."+h)))return u.href}catch(e){}return ""};
  const titleOf={movie:"Película",series:"Serie",anime:"Anime",doc:"Documental"};
  const sourceName={archive:"Internet Archive",tv:"TVmaze",anime:"Jikan / MyAnimeList",open:"Blender Open Movies",external:"Extensión instalada"};
  const openFilms=[
    {key:"open:bunny",source:"open",ty:"movie",title:"Big Buck Bunny",year:"2008",summary:"Cortometraje de animación de Blender Foundation · CC BY 3.0.",genres:["Animación","Comedia"],rating:null,url:"https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",downloadable:true},
    {key:"open:sintel",source:"open",ty:"movie",title:"Sintel",year:"2010",summary:"Cortometraje de fantasía de Blender Foundation · CC BY 3.0.",genres:["Animación","Fantasía"],rating:null,url:"https://storage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",downloadable:true},
    {key:"open:steel",source:"open",ty:"movie",title:"Tears of Steel",year:"2012",summary:"Cortometraje de ciencia ficción de Blender Foundation · CC BY 3.0.",genres:["Ciencia ficción"],rating:null,url:"https://storage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",downloadable:true},
    {key:"open:elephants",source:"open",ty:"movie",title:"Elephants Dream",year:"2006",summary:"Cortometraje de Blender Foundation · CC BY 2.5.",genres:["Animación"],rating:null,url:"https://storage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",downloadable:true}
  ];
  const playable=x=>x.source==="archive"||!!x.url;
  function normalize(source,x){
    if(source==="archive"){
      const id=String(x.identifier??"");if(!/^[A-Za-z0-9._-]+$/.test(id))return null;
      return {key:"archive:"+id,id,source,ty:"movie",title:clean(x.title)||id,year:clean(x.year),summary:clean(x.description),image:"https://archive.org/services/img/"+encodeURIComponent(id),genres:[],rating:null};
    }
    if(source==="tv"){x=x.show||x;if(!Number.isInteger(x.id))return null;
      return {key:"tv:"+x.id,id:x.id,source,ty:"series",title:clean(x.name),year:String(x.premiered||"").slice(0,4),summary:clean(x.summary),image:imageURL(x.image?.original||x.image?.medium),genres:(x.genres||[]).map(clean),rating:x.rating?.average??null,language:clean(x.language),duration:x.runtime,link:x.url};
    }
    if(!Number.isInteger(x.mal_id))return null;
    return {key:"anime:"+x.mal_id,id:x.mal_id,source,ty:"anime",title:clean(x.title_english||x.title),year:String(x.year||x.aired?.prop?.from?.year||""),summary:clean(x.synopsis),image:imageURL(x.images?.jpg?.large_image_url||x.images?.jpg?.image_url),genres:(x.genres||[]).map(g=>clean(g.name)),rating:x.score??null,episodeCount:x.episodes,duration:clean(x.duration)};
  }
  function endpoint(source,term){
    if(source==="archive"){
      let q="mediatype:movies AND collection:feature_films AND (licenseurl:http*publicdomain* OR licenseurl:http*creativecommons*)";
      const safe=term.replace(/[^\p{L}\p{N} .'-]/gu," ").trim();if(safe)q+=' AND title:"'+safe+'"';
      return "https://archive.org/advancedsearch.php?q="+encodeURIComponent(q)+"&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&fl%5B%5D=description&rows=24&page=1&sort%5B%5D=downloads+desc&output=json";
    }
    if(source==="tv")return term?"https://api.tvmaze.com/search/shows?q="+encodeURIComponent(term):"https://api.tvmaze.com/shows?page=0";
    return term?"https://api.jikan.moe/v4/anime?sfw=true&limit=20&q="+encodeURIComponent(term):"https://api.jikan.moe/v4/top/anime?sfw=true&limit=20";
  }
  async function request(source,term){
    const k=source+"|"+term;if(dataCache.has(k))return dataCache.get(k);
    const doc=await repoFetch(endpoint(source,term));
    const raw=source==="archive"?doc.response?.docs:source==="anime"?doc.data:doc;
    if(!Array.isArray(raw))throw Error("Respuesta no compatible");
    const out=raw.slice(0,source==="tv"?40:24).map(x=>normalize(source,x)).filter(x=>x&&x.title);
    dataCache.set(k,out);if(dataCache.size>30)dataCache.delete(dataCache.keys().next().value);return out;
  }
  function status(parent,message){const p=make("div","empty real-status",message);parent.append(p);return p}
  function section(parent,title){const sec=make("div","sec"),head=make("div","hd");head.append(make("h2","",title));sec.append(head);parent.append(sec);return sec}
  function setImage(node,url){const safe=imageURL(url);if(safe)node.style.backgroundImage='linear-gradient(0deg,#000b,transparent 65%),url("'+safe.replace(/["\\]/g,"")+'")';else node.style.background="linear-gradient(145deg,#323745,#111119)";node.style.backgroundSize="cover";node.style.backgroundPosition="center"}
  function card(x,wide=false){const p=make("button","p real-poster"+(wide?" w":""));p.type="button";p.style.border="0";p.style.textAlign="left";setImage(p,x.image);p.append(make("span","",x.title));p.onclick=()=>detail(x);return p}
  function rowOf(parent,title,list){if(!list.length)return;const sec=section(parent,title),row=make("div","row");list.forEach(x=>row.append(card(x)));sec.append(row)}
  function header(parent,title){const h=make("div","pad");h.style.paddingTop="18px";h.append(make("h1","",title));parent.append(h)}
  function isSaved(x){return saved.some(s=>s.key===x.key)}
  function toggle(x){saved=isSaved(x)?saved.filter(s=>s.key!==x.key):[x,...saved];write(rootKey,saved);toast(isSaved(x)?"Añadida a Guardadas":"Quitada de Guardadas")}
  function launch(x){if(playable(x)){window.bankaiPlay(x);return}toast("No hay una fuente de video vinculada a este título")}
  function detail(x){
    const token=++detailGeneration,p=$("#detail");p.replaceChildren();p.classList.add("on");p.scrollTop=0;
    const back=btn("‹",()=>{detailGeneration++;closeDetail()},"back");p.append(back);
    const hero=make("div","dh");setImage(hero,x.image);p.append(hero);
    const body=make("div","pad");body.style.cssText="margin-top:-90px;position:relative";body.append(make("div","tag",titleOf[x.ty]),make("h1","",x.title));
    body.append(make("div","meta",[x.year,x.rating!=null?"★ "+x.rating:"",x.language,x.duration?String(x.duration)+(typeof x.duration==="number"?" min":""):"",...x.genres].filter(Boolean).join(" · ")));
    const acts=make("div","acts");acts.append(btn(playable(x)?"▶ Reproducir":"Sin fuente de video",()=>launch(x),"btn pri"),btn(isSaved(x)?"✓ Guardada":"＋ Guardar",()=>{toggle(x);detail(x)}));body.append(acts);
    const syn=make("p","syn x",x.summary||"Sin descripción disponible.");syn.style.marginTop="16px";body.append(syn,make("div","meta","Información: "+(x.provider||sourceName[x.source]||"Proveedor")));
    if(x.source==="archive")body.append(make("p","real-status","El motor comprobará la licencia y disponibilidad del archivo antes de reproducir."));
    else if(!playable(x))body.append(make("p","real-status","Ficha informativa. El catálogo no proporciona el video completo."));
    p.append(body);
    if(x.source==="tv"||x.source==="anime"){
      const sec=section(p,"Episodios"),loading=status(sec,"Cargando episodios…");
      const url=x.source==="tv"?"https://api.tvmaze.com/shows/"+x.id+"/episodes":"https://api.jikan.moe/v4/anime/"+x.id+"/episodes";
      repoFetch(url).then(doc=>{
        if(token!==detailGeneration||!p.classList.contains("on"))return;loading.remove();
        const eps=x.source==="tv"?doc:doc.data;if(!Array.isArray(eps)||!eps.length){status(sec,"Sin información de episodios.");return}
        let season=null;
        eps.slice(0,100).forEach(e=>{if(x.source==="tv"&&e.season!==season){season=e.season;sec.append(make("div","lbl","Temporada "+season))}
          const line=make("div","ep"),box=make("div","");box.style.flex="1";
          box.append(make("h3","",(e.number??e.mal_id??"")+" · "+clean(e.name||e.title)),make("p","",clean(e.summary||e.aired||"")));line.append(box);sec.append(line);
        });
      }).catch(()=>{if(token===detailGeneration)loading.textContent="No se pudieron consultar los episodios."});
    }
  }
  function renderHome(){
    const p=$("#home");p.replaceChildren();clearInterval(heroTimer);
    const logo=make("div","logo");logo.innerHTML='<svg viewBox="0 0 100 100" style="width:36px;height:36px"><use href="#bmk"/></svg>';p.append(logo);
    if(!entries.length){const h=make("div","hero");h.style.cssText="height:220px;display:grid;place-items:center";h.append(make("h2","","BANKAI BOX"));p.append(h);status(p,"Consultando catálogos reales…");return}
    const featured=entries.filter(x=>x.image).slice(0,4);if(featured.length){
      let i=0;const hero=make("div","hero"),slides=featured.map(x=>{const sl=make("div","slide");setImage(sl,x.image);sl.append(make("div","tag",titleOf[x.ty]),make("h1","",x.title),make("div","tag",[x.year,x.rating!=null?"★ "+x.rating:""].filter(Boolean).join(" · ")));
        const acts=make("div","acts");acts.append(btn("Ver detalles",()=>detail(x),"btn pri"),btn(isSaved(x)?"✓ Mi lista":"＋ Mi lista",()=>{toggle(x);renderHome()},"btn gl"));sl.append(acts);hero.append(sl);return sl});
      slides[0].classList.add("on");p.append(hero);heroTimer=setInterval(()=>{if(active!=="home")return;slides[i].classList.remove("on");i=(i+1)%slides.length;slides[i].classList.add("on")},5000);
    }
    rowOf(p,"Películas",entries.filter(x=>x.ty==="movie"));rowOf(p,"Series",entries.filter(x=>x.ty==="series"));rowOf(p,"Anime",entries.filter(x=>x.ty==="anime"));
    if(saved.length)rowOf(p,"Mi lista",saved.slice(0,12));
    const foot=make("div","pad real-status","Catálogos: Internet Archive · Blender Open Movies · TVmaze · Jikan. Las fichas no garantizan disponibilidad de video.");foot.style.marginTop="20px";p.append(foot);
  }
  async function loadHome(){
    renderHome();const res=await Promise.allSettled(["archive","tv","anime"].map(s=>request(s,"")));
    entries=[...openFilms,...res.flatMap(x=>x.status==="fulfilled"?x.value:[])];renderHome();
    if(res.some(x=>x.status==="rejected")){const p=$("#home");const x=make("div","pad real-status","Algunos catálogos no respondieron.");x.append(btn("Reintentar",loadHome,"chip"));p.append(x)}
    if(!entries.length){$("#home").querySelector(".empty").textContent="No se pudo cargar el catálogo."}
  }
  function explore(){
    const p=$("#explore");p.replaceChildren();header(p,"Explorar");
    const field=make("div","search"),input=make("input","");input.placeholder="Buscar películas, series y anime";input.value=search;field.append(input);p.append(field);
    const chips=make("div","chips");for(const [id,label] of [["all","Todo"],["movie","Películas"],["series","Series"],["anime","Anime"]]){chips.append(btn(label,()=>{category=id;explore()},"chip"+(category===id?" on":"")))}p.append(chips);
    const results=make("div","");p.append(results);
    const render=list=>{results.replaceChildren();if(!list.length){status(results,"Sin resultados.");return}const grid=make("div","grid");list.forEach(x=>grid.append(card(x)));results.append(grid)};
    const run=async()=>{const token=++generation;const term=search.trim();if(!term){render(entries.filter(x=>category==="all"||x.ty===category));return}results.replaceChildren();status(results,"Buscando…");
      const sources=category==="all"?["archive","tv","anime"]:category==="movie"?["archive"]:category==="series"?["tv"]:["anime"];
      const res=await Promise.allSettled(sources.map(s=>request(s,term)));if(token!==generation||active!=="explore")return;
      render([...(category==="all"||category==="movie"?openFilms.filter(x=>(x.title+" "+x.genres.join(" ")).toLowerCase().includes(term.toLowerCase())):[]),...res.flatMap(x=>x.status==="fulfilled"?x.value:[])]);if(res.some(x=>x.status==="rejected"))results.append(make("p","pad real-status","Alguna fuente no respondió. Prueba otra vez."));
    };
    input.oninput=()=>{search=input.value;generation++;clearTimeout(searchTimer);searchTimer=setTimeout(run,550)};run();
  }
  function savedPage(){const p=$("#saved");p.replaceChildren();header(p,"Guardadas");if(!saved.length){status(p,"Todavía no tienes títulos guardados.");return}const grid=make("div","grid");saved.forEach(x=>grid.append(card(x)));p.append(grid)}
  function downloadsPage(){const p=$("#downloads");p.replaceChildren();header(p,"Descargas");const box=make("div","card");box.id="realDownloads";p.append(box);status(box,"Consultando descargas…");if(window.BankaiNative)BankaiNative.listDownloads();else status(box,"Disponible en Android");}
  window.bankaiDownloads=list=>{const box=$("#realDownloads");if(!box)return;box.replaceChildren();if(!list.length){status(box,"No tienes descargas.");return}for(const d of list){const line=rl(d.title,d.status===8?"Disponible sin conexión":d.status===16?"Error":d.total>0?Math.round(d.done/d.total*100)+"%":"En espera");if(d.status===8)line.append(btn("▶",()=>window.bankaiPlay({key:d.key,title:d.title,source:"offline"}),"chip"));line.append(btn("Eliminar",()=>confirmDel(()=>BankaiNative.deleteDownload(d.key),1),"chip"));box.append(line)}};
  setInterval(()=>{if(active==="downloads"&&window.BankaiNative)BankaiNative.listDownloads()},2500);
  window.bankaiOpenCatalog=async(name,url)=>{
    go("explore");const p=$("#explore");p.replaceChildren();header(p,name);const load=status(p,"Cargando catálogo…");const t=++generation;
    try{const doc=await repoFetch(url);if(t!==generation||active!=="explore")return;load.remove();const items=Array.isArray(doc.items)?doc.items:[];const list=items.slice(0,1000).flatMap((v,i)=>{try{let u=validRepoURL(v.url);return [{key:"external:"+url+"#"+i,source:"external",provider:name,ty:"movie",title:clean(v.title)||"Video",summary:clean(v.description),genres:[],url:u,rating:null}]}catch(e){return []}});
    const field=make("div","search"),input=make("input","");input.placeholder="Buscar en "+name;field.append(input);p.append(field);const grid=make("div","grid");p.append(grid);const draw=()=>{grid.replaceChildren();list.filter(x=>x.title.toLowerCase().includes(input.value.toLowerCase())).slice(0,100).forEach(x=>grid.append(card(x)))};input.oninput=draw;draw();if(!list.length)status(p,"Sin títulos compatibles.");
    }catch(e){if(t===generation)load.textContent="No se pudo cargar el catálogo: "+e.message;}
  };
  function profile(){
    const p=$("#profile");p.replaceChildren();header(p,"Perfil");
    const box=make("div","card");box.style.marginTop="20px";box.append(rl("Bankai Box","Versión 0.7.0 · Android"));p.append(box);
    p.append(make("div","lbl","Personalización"));const theme=make("div","card"),tr=rl("Tema","Selecciona la apariencia");tr.append(btn("Cambiar",()=>{sheet("<h2>Tema</h2>");for(const [k,l] of [["dark","Oscuro"],["light","Claro"],["amoled","AMOLED"]])$("#sheet").append(btn(l,()=>{document.documentElement.dataset.theme=k;write("bankai.theme",k);closeSheet()},"btn"));},"chip"));theme.append(tr);p.append(theme);
    p.append(make("div","lbl","Extensiones y proveedores"));const panel=make("div","card");panel.id="repoPanel";p.append(panel);renderRepoPanel();
    p.append(make("div","lbl","Información"));const info=make("div","card");info.append(rl("Catálogos de metadatos","Internet Archive · TVmaze (CC BY-SA) · Jikan / MyAnimeList"),rl("Reproducción","Media3 ExoPlayer · fuentes compatibles y autorizadas"));p.append(info);
  }
  go=function(k){generation++;detailGeneration++;closeSheet();closeDetail();if($("#player").classList.contains("on"))stop();active=k;$$(".scr:not(.full)").forEach(s=>s.classList.toggle("on",s.id===k));$$("nav button").forEach(b=>b.classList.toggle("on",b.dataset.k===k));({home:renderHome,explore,saved:savedPage,downloads:downloadsPage,profile}[k]||renderHome)();$("#"+k).scrollTop=0};
  const theme=read("bankai.theme","dark");if(["dark","light","amoled"].includes(theme))document.documentElement.dataset.theme=theme;
  go("home");loadHome();
})();
