// Declarative repositories. Replace placeholder URLs with compatible authorized JSON indexes.
const DEFAULT_REPOSITORIES=Object.freeze([]);
const REPO_KEY="bankai.repositories.v1";
function validRepoURL(value){
  const u=new URL(value.trim());
  if(u.protocol!=="https:"||u.username||u.password||u.hash||u.port)throw Error("Usa una URL HTTPS sin credenciales");
  return u.href;
}
function parseRepo(doc){
  if(!doc||doc.schemaVersion!==1||!Array.isArray(doc.extensions)||doc.extensions.length>500)throw Error("Índice JSON incompatible");
  const ids=new Set();
  return doc.extensions.map(e=>{
    if(!e||typeof e.id!=="string"||!/^[a-zA-Z0-9._-]{1,80}$/.test(e.id)||ids.has(e.id)||typeof e.name!=="string"||!e.name.trim()||e.name.length>150||typeof e.catalog!=="string")throw Error("Extensión inválida");
    ids.add(e.id);
    return {id:e.id,name:e.name.trim(),description:typeof e.description==="string"?e.description.slice(0,400):"",catalog:validRepoURL(e.catalog)};
  });
}
function initialRepos(){
  try{
    const s=JSON.parse(localStorage.getItem(REPO_KEY));
    if(s&&Array.isArray(s.repos)&&Array.isArray(s.installed)&&s.repos.length<=30){
      return {auto:s.auto!==false,installed:s.installed.filter(x=>typeof x==="string"),repos:s.repos.map(r=>({url:validRepoURL(r.url),enabled:r.enabled!==false,items:parseRepo({schemaVersion:1,extensions:r.items||[]})}))};
    }
  }catch(e){}
  return {auto:true,installed:[],repos:DEFAULT_REPOSITORIES.map(url=>({url,enabled:true,items:[]}))};
}
const repoState=initialRepos(),repoStatus=new Map(),repoRequests=new Map();
repoState.repos=repoState.repos.filter(r=>!["example.com","example.org","example.net"].includes(new URL(r.url).hostname));
const BUILTIN_PROVIDERS=[["Internet Archive","Películas abiertas · reproducción"],["Blender Open Movies","Animación abierta · reproducción"],["TVmaze","Series · información y episodios"],["Jikan","Anime · información y episodios"]];
function saveRepoState(){try{localStorage.setItem(REPO_KEY,JSON.stringify(repoState));}catch(e){toast("No se pudo guardar la configuración");}}
function rn(tag,cls,t){const n=document.createElement(tag);if(cls)n.className=cls;if(t!==undefined)n.textContent=t;return n;}
function rb(t,fn){const b=rn("button","chip",t);b.type="button";b.onclick=fn;return b;}
function rl(title,desc){const r=rn("div","li"),box=rn("div","");box.style.cssText="min-width:0;flex:1;overflow-wrap:anywhere";box.append(rn("b","",title),rn("small","",desc));r.append(box);return r;}
async function repoFetch(url){
  const u=new URL(url);
  if(["example.com","example.org","example.net"].includes(u.hostname))throw Error("URL de ejemplo: reemplázala por un índice real");
  if(window.BankaiNative){
    // Native WebView requests use an asynchronous callback.
    return new Promise((resolve,reject)=>{
      const id=String(++repoFetchSequence);
      const timer=setTimeout(()=>{pendingRepoFetch.delete(id);reject(Error("Tiempo de espera agotado"));},18000);
      pendingRepoFetch.set(id,{resolve,reject,timer});
      BankaiNative.fetchRepository(id,url);
    });
  }
  const ctrl=new AbortController(),timer=setTimeout(()=>ctrl.abort(),12000);
  try{
    const res=await fetch(url,{signal:ctrl.signal,credentials:"omit",redirect:"error",cache:"no-store",headers:{Accept:"application/json"}});
    if(!res.ok)throw Error("HTTP "+res.status);
    if(!res.body||!res.body.getReader)throw Error("Lectura de respuesta no disponible");
    const reader=res.body.getReader(),decoder=new TextDecoder();let total=0,result="";
    while(true){const x=await reader.read();if(x.done)break;total+=x.value.byteLength;if(total>1048576){await reader.cancel();throw Error("Índice demasiado grande");}result+=decoder.decode(x.value,{stream:true});}
    return JSON.parse(result+decoder.decode());
  }finally{clearTimeout(timer);}
}
let repoFetchSequence=0;const pendingRepoFetch=new Map();
window.bankaiRepositoryResult=(id,result,error)=>{
  const p=pendingRepoFetch.get(id);if(!p)return;clearTimeout(p.timer);pendingRepoFetch.delete(id);
  if(error)p.reject(Error(error));else try{p.resolve(JSON.parse(result));}catch(e){p.reject(Error("JSON inválido"));}
};
async function refreshOne(r){
  if(!r.enabled)return;const token={};repoRequests.set(r.url,token);repoStatus.set(r.url,"Consultando…");renderRepoPanel();
  try{
    const items=parseRepo(await repoFetch(r.url));
    if(!repoState.repos.includes(r)||!r.enabled||repoRequests.get(r.url)!==token)return;
    r.items=items;const prefix=r.url+"#",keys=new Set(items.map(e=>prefix+e.id));
    repoState.installed=repoState.installed.filter(k=>!k.startsWith(prefix)||keys.has(k));
    repoStatus.set(r.url,items.length+" extensiones disponibles");saveRepoState();
  }catch(e){if(repoState.repos.includes(r)&&r.enabled&&repoRequests.get(r.url)===token)repoStatus.set(r.url,(r.items.length?"Caché · ":"")+e.message);}
  finally{renderRepoPanel();}
}
function refreshAll(){return Promise.allSettled(repoState.repos.filter(r=>r.enabled).map(refreshOne));}
function addRepository(){
  sheet("<h2>Añadir repositorio</h2><div class='search' style='margin:12px 0'><input id='repoUrl' type='url' placeholder='https://…/extensions.json'></div><p id='repoError' style='color:var(--a);font-size:13px'></p><button id='repoAdd' class='btn pri' style='width:100%;justify-content:center'>Añadir</button>");
  $("#repoAdd").onclick=()=>{
    try{
      const url=validRepoURL($("#repoUrl").value);if(repoState.repos.some(r=>r.url===url))throw Error("Ya existe este repositorio");if(repoState.repos.length>=30)throw Error("Máximo 30 repositorios");
      const r={url,enabled:true,items:[]};repoState.repos.push(r);saveRepoState();closeSheet();renderRepoPanel();refreshOne(r);
    }catch(e){$("#repoError").textContent=e.message;}
  };
}
let repoFilter="";
function renderRepoList(){
  const list=$("#repoList");if(!list)return;list.replaceChildren();
  const term=repoFilter.toLowerCase();let count=0;
  for(const [name,desc] of BUILTIN_PROVIDERS){if(!(name+" "+desc).toLowerCase().includes(term))continue;const row=rl(name,desc);row.append(rn("span","chip","Integrada"));list.append(row);count++;}
  for(const r of repoState.repos.filter(x=>x.enabled))for(const e of r.items){
    if(!(e.name+" "+e.description).toLowerCase().includes(term))continue;
    const key=r.url+"#"+e.id,installed=repoState.installed.includes(key);count++;
    const row=rl(e.name,(installed?"Instalada":"Disponible")+(e.description?" · "+e.description:""));
    const controls=rn("div","");controls.style.cssText="display:flex;flex-direction:column;gap:6px";
    if(installed)controls.append(rb("Explorar",()=>{if(window.bankaiOpenCatalog)window.bankaiOpenCatalog(e.name,e.catalog);}));
    controls.append(rb(installed?"Quitar":"Instalar",()=>{repoState.installed=installed?repoState.installed.filter(x=>x!==key):[...repoState.installed,key];saveRepoState();renderRepoList();}));
    row.append(controls);list.append(row);
  }
  if(!count)list.append(rl("Sin resultados","Prueba otro nombre."));
}
function renderRepoPanel(){
  const p=$("#repoPanel");if(!p)return;p.replaceChildren();
  const header=rn("div","li");header.append(rb("Añadir repositorio opcional",addRepository),rb("Actualizar",refreshAll));p.append(header);
  const auto=rl("Actualización al abrir","Carga los índices activos");auto.append(rb(repoState.auto?"Activada":"Desactivada",()=>{repoState.auto=!repoState.auto;saveRepoState();renderRepoPanel();}));p.append(auto);
  for(const r of repoState.repos){
    const row=rl(new URL(r.url).hostname,(r.enabled?(repoStatus.get(r.url)||"Sin consultar"):"Desactivado")+" · "+r.url);
    const controls=rn("div","");controls.style.cssText="display:flex;flex-direction:column;gap:6px";
    controls.append(rb(r.enabled?"Desactivar":"Activar",()=>{r.enabled=!r.enabled;repoRequests.delete(r.url);saveRepoState();renderRepoPanel();if(r.enabled)refreshOne(r);}),rb("Quitar",()=>confirmDel(()=>{repoRequests.delete(r.url);repoState.repos=repoState.repos.filter(x=>x!==r);repoState.installed=repoState.installed.filter(k=>!k.startsWith(r.url+"#"));saveRepoState();renderRepoPanel();},1)));
    row.append(controls);p.append(row);
  }
  const search=rn("div","search"),input=rn("input","");input.placeholder="Buscar extensiones…";input.value=repoFilter;input.oninput=()=>{repoFilter=input.value;renderRepoList();};search.append(input);p.append(search);
  const list=rn("div","");list.id="repoList";p.append(list);renderRepoList();
}
const originalProfile=rProf;
rProf=function(){
  originalProfile();
  const title=[...$("#profile").querySelectorAll(".lbl")].find(x=>x.textContent==="Extensiones y proveedores");
  if(title){const panel=rn("div","card");panel.id="repoPanel";title.nextElementSibling.replaceWith(panel);renderRepoPanel();}
  const info=rn("div","card");const preview=rl("Interfaz de prueba","Las portadas, estadísticas y controles del prototipo son demostraciones. El motor de video real se conserva por separado.");
  preview.append(rb("Motor real",()=>{go("home");}));info.append(preview);$("#profile").append(info);
};
const note=rn("div","pad","Prototipo visual · contenido de demostración");note.style.cssText="font-size:12px;color:var(--m);padding-top:12px";$("#home").append(note);
if(repoState.auto)refreshAll();
