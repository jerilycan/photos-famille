const fs=require('fs'),vm=require('vm'),http=require('http'),cr=require('crypto');
const props={DOSSIER_ID:'album',CODE:'FAMILLE1',CLE_CADRE:'CADRE12345'};
const it=a=>{let i=0;return{hasNext:()=>i<a.length,next:()=>a[i++]}};
const mk=(id,nom,mime,buf,parent)=>({id,trash:false,getId:()=>id,getName:()=>nom,getMimeType:()=>mime,getSize:()=>buf.length,isTrashed(){return this.trash},getParents:()=>it([{getId:()=>parent}]),getBlob:()=>({getBytes:()=>buf})});
const F={}; const add=(...a)=>F[a[0]]=mk(...a);
let k=0; for (const n of fs.readdirSync(__dirname+'/photos').sort()) add('photo'+(++k), n, 'image/jpeg', fs.readFileSync(__dirname+'/photos/'+n), 'album');
add('casse','c.jpg','image/jpeg',Buffer.from('CASSE'),'album');
const ctx={console,PropertiesService:{getScriptProperties:()=>({getProperty:k=>props[k]||null})},Utilities:{base64Encode:b=>b.toString('base64')},
DriveApp:{getFolderById:()=>({getFiles:()=>it(Object.values(F).filter(f=>!f.trash&&f.getParents().next().getId()==='album'))}),getFileById:id=>{if(!F[id])throw Error('x');return F[id]}},
ContentService:{MimeType:{JSON:1},createTextOutput:t=>({setMimeType:()=>t})}};
vm.createContext(ctx);vm.runInContext(fs.readFileSync(__dirname+'/Code.gs','utf8'),ctx);
let rep={},n=0,lectures=0;
http.createServer((q,r)=>{let b='';q.on('data',d=>b+=d).on('end',()=>{
 if(q.url=='/n')return r.end(''+lectures);
 if(q.url=='/corbeille'){F.photo1.trash=true;return r.end()}
 if(q.method=='POST'){if(b.includes('lirePhoto'))lectures++;rep[++n]=ctx.doPost({postData:{contents:b}});r.writeHead(302,{Location:'/echo/'+n});return r.end()}
 r.end(rep[q.url.split('/').pop()])})}).listen(8099);
