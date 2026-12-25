import * as T from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'
import { penLabel, penStatus, houseStatus, selectVisibleHouses, type ScreenHouse,type ScreenPen } from './model'
export type StagePick={houseId:string;penId?:string}
export interface StageLabel extends StagePick {id:string;kind:'house'|'pen';name:string;meta:string;tone:string;x:number;y:number;selected:boolean}
interface Anchor extends Omit<StageLabel,'x'|'y'|'selected'>{pos:T.Vector3}
interface Barn {house:ScreenHouse;x:number;z:number;w:number;d:number}
interface PenShape {pen:ScreenPen;x:number;z:number;w:number;d:number;houseId:string}
type Batch={geo:T.BufferGeometry;mat:T.Material;matrices:T.Matrix4[]}
const palette:Record<string,[string,string?,number?]>={
 terrain:['#0d2440'],slab:['#123556'],slabSide:['#102744'],apron:['#1d4164'],road:['#0a2038'],lane:['#2276b3','#1b65a4',.55],
 floor:['#1d3d59'],aisle:['#365c76'],wall:['#285579'],steel:['#295778','#104071',.24],beam:['#3c75a3','#115a9b',.26],roof:['#205887'],roofGlass:['#3379ac','#154d8e',.22],ridge:['#4b9ccb','#0f71b9',.42],
 window:['#73c5ee','#269fe1',.68],post:['#3d799c'],gate:['#467fa4'],tree:['#184361'],trunk:['#23445a'],grass:['#173950'],pig:['#94bfd4'],pigHead:['#c0d9e0'],pigNose:['#a5a3b1'],pigEye:['#153147'],
 recorded:['#235b82'],empty:['#204963'],unknown:['#37465c'],disabled:['#283342'],alert:['#76512f','#68350e',.30],
}
const direction=new T.Vector3(.62,.76,1.12).normalize()
const clip=(x:number,min:number,max:number)=>Math.min(max,Math.max(min,x))
export class ScreenScene{
 private scene=new T.Scene();private camera=new T.PerspectiveCamera(37,1,.1,320)
 private world=new T.Group();private keyLight=new T.DirectionalLight(0xb9dcff,1.75);private renderer:T.WebGLRenderer;private controls:OrbitControls;private highlight=new T.Group()
 private materials=new Map<string,T.Material>();private resources=new Set<T.BufferGeometry>();private otherMaterials=new Set<T.Material>()
 private batches=new Map<string,Batch>();private lineBatches=new Map<string,number[]>();private boxGeo!:T.BoxGeometry;private cylinderGeo!:T.CylinderGeometry;private sphereGeo!:T.SphereGeometry;private coneGeo!:T.ConeGeometry;private boxEdges!:T.EdgesGeometry
 private anchors:Anchor[]=[];private pickables:T.Object3D[]=[];private barns:Barn[]=[];private penShapes:PenShape[]=[]
 private visibleHouses:ScreenHouse[]=[];private width=20;private depth=18;private selection:StagePick={houseId:''};private signature='';private layoutSignature=''
 private resize:ResizeObserver;private raf=0;private disposed=false;private visible=true;private previousAspect=0;private down?:{x:number;y:number}
 private raycaster=new T.Raycaster();private pointer=new T.Vector2()
 private pigCount=0;private penCount=0;private detailsOmitted=false
 constructor(private host:HTMLElement,private choose:(pick:StagePick)=>void,private labels:(labels:StageLabel[])=>void,private failed:(reason:string)=>void){
  this.renderer=new T.WebGLRenderer({antialias:true,alpha:true,powerPreference:'high-performance'})
  this.renderer.outputColorSpace=T.SRGBColorSpace;this.renderer.toneMapping=T.ACESFilmicToneMapping;this.renderer.toneMappingExposure=1.12
  this.renderer.setClearColor(0x030e20,0);this.renderer.shadowMap.enabled=true;this.renderer.shadowMap.type=T.PCFShadowMap;this.renderer.shadowMap.autoUpdate=false;this.scene.fog=new T.Fog(0x06152b,42,145)
  const canvas=this.renderer.domElement;canvas.tabIndex=0;canvas.dataset.screenRenderer='threejs';canvas.setAttribute('aria-label','猪场三维示意，拖动旋转、滚轮缩放、Home复位；场舍与栏位也可由标签选择')
  this.host.appendChild(canvas)
  this.scene.add(this.world,this.highlight,new T.HemisphereLight(0x9bcfff,0x092048,1.75))
  this.keyLight.position.set(-28,35,22);this.keyLight.castShadow=true;this.keyLight.shadow.mapSize.set(1024,1024);this.keyLight.shadow.bias=-.00018;this.keyLight.shadow.normalBias=.045;this.scene.add(this.keyLight,this.keyLight.target)
  const rim=new T.DirectionalLight(0x338ceb,1.10);rim.position.set(20,11,-24);this.scene.add(rim)
  this.controls=new OrbitControls(this.camera,canvas);this.controls.enableDamping=false;this.controls.enablePan=true;this.controls.minPolarAngle=.45;this.controls.maxPolarAngle=Math.PI*.45;this.controls.minDistance=5;this.controls.maxDistance=280;this.controls.addEventListener('change',this.request)
  canvas.addEventListener('pointerdown',this.pointerDown);canvas.addEventListener('pointerup',this.pointerUp);canvas.addEventListener('pointercancel',this.cancelPointer);canvas.addEventListener('keydown',this.keydown);canvas.addEventListener('webglcontextlost',this.contextLost)
  this.resize=new ResizeObserver(this.resizeNow);this.resize.observe(host);this.resizeNow()
 }
 private own<G extends T.BufferGeometry>(g:G):G{this.resources.add(g);return g}
 private material(key:string){let mat=this.materials.get(key);if(!mat){const p=palette[key]??palette.floor!;mat=new T.MeshStandardMaterial({color:p[0],roughness:.75,metalness:key==='steel'||key==='ridge'?.24:.04,emissive:p[1]??'#000000',emissiveIntensity:p[2]??0,flatShading:true,transparent:key==='roofGlass',opacity:key==='roofGlass'?.40:1,depthWrite:key!=='roofGlass'});this.materials.set(key,mat)}return mat}
 private transform(x:number,y:number,z:number,w:number,h:number,d:number,rx=0,ry=0,rz=0){return new T.Matrix4().compose(new T.Vector3(x,y,z),new T.Quaternion().setFromEuler(new T.Euler(rx,ry,rz)),new T.Vector3(w,h,d))}
 private instance(key:string,g:T.BufferGeometry,m:T.Material,mx:T.Matrix4){
  const id=key+':'+g.uuid;let b=this.batches.get(id);if(!b){b={geo:g,mat:m,matrices:[]};this.batches.set(id,b)}b.matrices.push(mx)
 }
 private addEdges(mx:T.Matrix4,tone:string){
  let a=this.lineBatches.get(tone);if(!a){a=[];this.lineBatches.set(tone,a)}
  const attr=this.boxEdges.getAttribute('position');const v=new T.Vector3()
  for(let i=0;i<attr.count;i++){v.fromBufferAttribute(attr,i).applyMatrix4(mx);a.push(v.x,v.y,v.z)}
 }
 private block(key:string,x:number,y:number,z:number,w:number,h:number,d:number,edge?:string,rx=0,ry=0,rz=0){
  const mx=this.transform(x,y,z,w,h,d,rx,ry,rz);this.instance(key,this.boxGeo,this.material(key),mx);if(edge)this.addEdges(mx,edge)
 }
 private round(key:string,g:T.BufferGeometry,x:number,y:number,z:number,w:number,h:number,d:number,rx=0,ry=0,rz=0){this.instance(key,g,this.material(key),this.transform(x,y,z,w,h,d,rx,ry,rz))}
 private line(color:string,pts:number[]){let a=this.lineBatches.get(color);if(!a){a=[];this.lineBatches.set(color,a)}a.push(...pts)}
 private fitLayout(source:ScreenHouse[]){
  const visible=selectVisibleHouses(source,this.selection.houseId,9);this.visibleHouses=visible
  const cols=Math.min(3,Math.max(1,Math.ceil(Math.sqrt(visible.length)))),rows=Math.ceil(visible.length/cols)
  const specs=visible.map(h=>({house:h,w:Math.max(12,Math.min(36,Math.ceil(Math.max(1,h.penCount)/2)*4.6+4.2)),d:12.2}))
  const rowWidths=Array.from({length:rows},(_,i)=>specs.slice(i*cols,(i+1)*cols).reduce((s,h)=>s+h.w,0)+(Math.min(cols,specs.length-i*cols)-1)*5.6)
  const insideWidth=Math.max(12,...rowWidths),insideDepth=Math.max(12.2,rows*12.2+(rows-1)*5.6)
  this.width=insideWidth+10;this.depth=insideDepth+10
  this.barns=specs.map((h,i)=>{const row=Math.floor(i/cols),column=i%cols;const rowSpecs=specs.slice(row*cols,row*cols+column);return {...h,x:-rowWidths[row]!/2+rowSpecs.reduce((s,p)=>s+p.w+5.6,0)+h.w/2,z:-insideDepth/2+row*17.8+6.1}})
 }
 private ground(){
  const w=this.width,d=this.depth
  // All civil engineering surroundings are purely schematic; no extra barn/device records.
  const plane=new T.Mesh(this.own(new T.PlaneGeometry(250,250)),this.material('terrain'));plane.rotation.x=-Math.PI/2;plane.position.y=-1.6;plane.receiveShadow=true;this.world.add(plane)
  const grid=new T.GridHelper(144,144,0x1f5790,0x15334e);grid.position.y=-1.58;this.resources.add(grid.geometry);const gm=grid.material as T.Material;gm.transparent=true;gm.opacity=.25;this.otherMaterials.add(gm);this.world.add(grid)
  this.block('slabSide',0,-.65,0,w+1.3,1.0,d+1.3,'#214f7a')
  this.block('slab',0,-.12,0,w,.19,d,'#367caf')
  this.block('terrain',0,.02,0,w-1.3,.08,d-1.3,'#245581')
  for(const sign of [-1,1]){
   this.block('road',sign*(w/2-2.25),.08,0,2.5,.12,d-1.25,'#326e9e')
   this.block('road',0,.08,sign*(d/2-2.25),w-1.25,.12,2.5,'#326e9e')
   for(let z=-d/2+3.8;z<d/2-3.4;z+=2.6)this.block('lane',sign*(w/2-2.25),.15,z,.055,.018,1.2)
   for(let x=-w/2+3.8;x<w/2-3.4;x+=2.6)this.block('lane',x,.15,sign*(d/2-2.25),1.2,.018,.055)
   this.block('grass',sign*(w/2-.9),.10,0,1,.17,d-1.3,'#245c7d')
   for(let z=-d/2+2;z<d/2-1.8;z+=4.3)this.tree(sign*(w/2-.9),z)
  }
  // Schematic approach paths and grid engraved into platform.
  for(let x=-w/2+4;x<w/2-3;x+=2)this.line('#224d6d',[x,.11,-d/2+4,x,.11,d/2-4])
  for(let z=-d/2+4;z<d/2-3;z+=2)this.line('#224d6d',[-w/2+4,.11,z,w/2-4,.11,z])
 }
 private tree(x:number,z:number){
  this.round('trunk',this.cylinderGeo,x,.45,z,.15,.8,.15);this.round('tree',this.coneGeo,x,1.2,z,.68,1.52,.68);this.round('tree',this.coneGeo,x,1.8,z,.46,1.12,.46)
 }
 private pickBox(x:number,y:number,z:number,w:number,h:number,d:number,pick:StagePick){
  const mat=new T.MeshBasicMaterial({transparent:true,opacity:0,depthWrite:false});this.otherMaterials.add(mat)
  const mesh=new T.Mesh(this.boxGeo,mat);mesh.position.set(x,y,z);mesh.scale.set(w,h,d);mesh.userData.pick=pick;this.world.add(mesh);this.pickables.push(mesh)
 }
 private pig(x:number,z:number,i:number){
  const yaw=i%2?.36:-.38
  const root=this.transform(x,.30,z,.70,.70,.70,0,yaw,0)
  const part=(key:string,g:T.BufferGeometry,xx:number,yy:number,zz:number,w:number,h:number,d:number,rx=0,ry=0,rz=0)=>this.instance(key,g,this.material(key),this.transform(xx,yy,zz,w,h,d,rx,ry,rz).premultiply(root))
  part('pig',this.sphereGeo,-.15,.62,0,.75,.42,.42)
  part('pigHead',this.sphereGeo,.53,.60,0,.40,.35,.37)
  part('pigNose',this.sphereGeo,.89,.55,0,.23,.19,.25)
  for(const side of [-1,1]){part('pigHead',this.coneGeo,.46,1.01,side*.23,.16,.34,.14,side*.3,0,-.12);part('pigEye',this.sphereGeo,.64,.69,side*.32,.045,.045,.045);for(const a of [-.56,.31])part('pigNose',this.boxGeo,a,.24,side*.26,.15,.40,.15)}
  part('pigNose',this.boxGeo,-.88,.74,0,.25,.075,.075,0,0,.5);this.pigCount++
 }
 private pen(p:PenShape){
  const {x,z,w,d,pen}=p,tone=penStatus(p.pen),edge=tone==='alert'?'#fbb665':tone==='unknown'?'#66829f':tone==='disabled'?'#58718a':'#56a9eb'
  this.block(tone,x,.35,z,w,.12,d,edge)
  this.pickBox(x,.42,z,w,.13,d,{houseId:p.houseId,penId:pen.id})
  for(const xx of [-w/2,w/2])for(const zz of [-d/2,d/2])this.block('post',x+xx,.92,z+zz,.10,1.10,.10,'#4a92c7')
  for(const y of [.67,1.02,1.24]){
   for(const s of [-1,1])this.block('steel',x+s*w/2,y,z,.09,.08,d,'#3e86bd')
   for(const s of [-1,1])this.block('steel',x,y,z+s*d/2,w,.075,.09,'#3e86bd')
  }
  for(let i=1;i<4;i++)this.block('gate',x-w/2+i*w/4,.94,z+d/2,.05,.53,.08,'#437fae')
  // Floor hatching is an architectural cue, not a measurement or extra pen.
  for(let i=1;i<5;i++)this.line('#345b78',[x-w/2+i*w/5,.42,z-d/2+.1,x-w/2+i*w/5,.42,z+d/2-.1])
  const n=pen.stockState==='RECORDED'?Math.min(4,pen.stockCount,Math.max(0,100-this.pigCount)):0
  for(let i=0;i<n;i++)this.pig(x+(i%2-.5)*w*.40,z+(Math.floor(i/2)-.5)*d*.38,i)
  this.anchors.push({id:pen.id,houseId:p.houseId,penId:pen.id,kind:'pen',name:pen.code,meta:penLabel(pen)+(pen.activeIncidentCount?' · '+pen.activeIncidentCount+' 异常':''),tone,pos:new T.Vector3(x,1.55,z+d*.15)})
  this.penCount++
 }
 private house(b:Barn,detailAllowed:boolean){
  const {house:h,x,z,w,d}=b,tone=houseStatus(h),edge=tone==='alert'?'#f4ae58':tone==='unknown'?'#7193b8':'#56b8f7'
  const glow=new T.ShaderMaterial({transparent:true,depthWrite:false,blending:T.AdditiveBlending,vertexShader:'varying vec2 p;void main(){p=uv;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.0);}',fragmentShader:'varying vec2 p;void main(){float d=length((p-.5)*2.);float a=.26*pow(max(0.,1.-d),1.65);gl_FragColor=vec4(.03,.24,.55,a);}'});this.otherMaterials.add(glow)
  const pool=new T.Mesh(this.own(new T.PlaneGeometry(w+7,d+7)),glow);pool.rotation.x=-Math.PI/2;pool.position.set(x,.16,z);this.world.add(pool)
  this.block('apron',x,.19,z,w+1.4,.16,d+1.4,'#326c9b')
  this.block('slabSide',x,.28,z,w+.4,.22,d+.4,edge)
  this.block('floor',x,.36,z,w,.10,d,'#6daede')
  this.pickBox(x,.39,z,w,.1,d,{houseId:h.id})
  this.block('aisle',x,.43,z,w-.35,.03,2.4,'#568ab2')
  // Rear and side wall architecture, with transparent/open front cutaway.
  this.block('wall',x,1.76,z-d/2+.10,w,2.65,.18,'#4c95c8')
  this.block('wall',x,.64,z+d/2-.09,w,.48,.18,'#5da4d7')
  for(const s of [-1,1]){
   this.block('wall',x+s*(w/2-.1),.82,z,.18,.81,d,'#4e91c5')
   this.block('wall',x+s*(w/2-.1),1.73,z-d*.31,.18,2.65,d*.38,'#4e91c5')
  }
  const bay=Math.max(2,Math.ceil(w/3.2)),pitch=.94,rafter=Math.hypot(d/2,pitch),angle=Math.atan2(pitch,d/2)
  for(let i=0;i<=bay;i++){
   const xx=x-w/2+i*w/bay
   for(const s of [-1,1]){
    this.block('post',xx,1.79,z+s*(d/2-.13),.13,2.80,.13,'#63baf4')
    this.block('beam',xx,3.64,z+s*d/4,.105,.105,rafter,'#63baf4',s*angle)
   }
   this.block('beam',xx,3.22,z,.10,.10,d,'#4595d6')
  }
  this.block('ridge',x,4.13,z,w+.4,.12,.12,'#8dd7ff')
  for(const s of [-1,1]){
   this.block('ridge',x,3.18,z+s*d/2,w+.35,.15,.15,'#7cc5f0')
   this.block('beam',x,3.66,z+s*d/4,w+.25,.09,.10,'#50a0db')
  }
  // A corrugated rear canopy; front roof is removed schematically so pens are actually visible.
  this.block('roof',x,3.68,z-d/4,w+.40,.085,rafter+.05,'#5bb5f8',-angle)
  for(let i=0;i<=Math.ceil(w/.58);i++){
   const xx=x-w/2+i*w/Math.ceil(w/.58)
   this.block('ridge',xx,3.73,z-d/4,.035,.025,rafter-.08,undefined,-angle)
  }
  // Narrow translucent front canopy and side glazing retain a clear view of the actual pens.
  this.block('roofGlass',x,3.37,z+d/2-.65,w+.4,.07,1.35,'#438abb',angle)
  for(const s of [-1,1])for(let i=0;i<2;i++)this.block('roofGlass',x+s*(w/2-.16),1.35,z+1.32+i*1.55,.055,.95,1.25,'#3978a8')
  // Glazed bands represent generic architectural windows, not IoT or installed equipment.
  for(let i=0;i<Math.max(2,Math.floor(w/1.7));i++){
   const n=Math.max(2,Math.floor(w/1.7)),xx=x-w/2+(i+.5)*w/n
   this.block('window',xx,2.05,z-d/2+.205,.88,.47,.045,'#86dafa')
   this.block('wall',xx,2.05,z-d/2+.23,.035,.47,.07)
  }
  for(const s of [-1,1])for(let i=0;i<3;i++)this.block('window',x+s*(w/2-.21),1.78,z-d/2+.65+i*.96,.05,.43,.67,'#7ed0fc')
  // Real pens only. The central open aisle and building shell are schematic.
  const pens=h.pens??[]
  if(detailAllowed&&pens.length){
   const ordered=[...pens].sort((a,b)=>a.code.localeCompare(b.code,'zh-CN',{numeric:true})||a.id.localeCompare(b.id)),columns=Math.ceil(ordered.length/2)
   const pw=(w-2.0)/Math.max(1,columns),pd=(d-3.5)/2
   ordered.forEach((p,i)=>{const px=x-w/2+1+(Math.floor(i/2)+.5)*pw,pz=z+(i%2===0?1:-1)*(1.22+pd/2);const shape={pen:p,x:px,z:pz,w:pw-.22,d:pd-.15,houseId:h.id};this.penShapes.push(shape);this.pen(shape)})
  }else if(h.penCount>0)this.detailsOmitted=true
  const meta=(h.recordedPenCount===0?'未登记':h.stockCount+' 头')+' · '+h.penCount+' 栏'+(h.activeIncidentCount?' · '+h.activeIncidentCount+' 异常':'')
  this.anchors.push({id:h.id,houseId:h.id,kind:'house',name:h.name,meta,tone,pos:new T.Vector3(x,4.85,z-d*.22)})
  this.line(edge,[x,3.9,z-d*.22,x,4.83,z-d*.22])
 }
 private disposeWorld(){
  this.world.traverse(o=>{if(o instanceof T.InstancedMesh)o.dispose()});this.world.clear();this.highlight.traverse(o=>{if(o instanceof T.LineSegments){o.geometry.dispose();(o.material as T.Material).dispose()}});this.highlight.clear()
  this.resources.forEach(g=>g.dispose());this.materials.forEach(m=>m.dispose());this.otherMaterials.forEach(m=>m.dispose())
  this.resources.clear();this.materials.clear();this.otherMaterials.clear();this.batches.clear();this.lineBatches.clear();this.anchors=[];this.pickables=[];this.penShapes=[]
 }
 update(houses:ScreenHouse[],selection:StagePick){
  if(this.disposed)return
  const visible=selectVisibleHouses(houses,selection.houseId,9)
  const detailLimited=visible.reduce((sum,h)=>sum+h.penCount,0)>100
  const signature=JSON.stringify(visible)+(detailLimited?selection.houseId:'')
  const layoutSignature=visible.map(h=>h.id+':'+(h.pens??[]).map(p=>p.id).join(',')).join('|')
  const topologyChanged=layoutSignature!==this.layoutSignature;this.layoutSignature=layoutSignature;this.selection=selection
  if(signature===this.signature){this.highlightSelection();this.request();return}
  this.signature=signature;this.disposeWorld();this.fitLayout(houses);this.pigCount=0;this.penCount=0;this.detailsOmitted=false
  this.boxGeo=this.own(new T.BoxGeometry(1,1,1));this.boxEdges=this.own(new T.EdgesGeometry(this.boxGeo));this.cylinderGeo=this.own(new T.CylinderGeometry(.5,.5,1,8));this.sphereGeo=this.own(new T.SphereGeometry(1,12,8));this.coneGeo=this.own(new T.ConeGeometry(.5,1,7))
  this.ground();const full=this.visibleHouses.reduce((s,h)=>s+h.penCount,0)<=100
  for(const b of this.barns)this.house(b,full||b.house.id===selection.houseId&&b.house.penCount<=100)
  for(const b of this.batches.values()){const mesh=new T.InstancedMesh(b.geo,b.mat,b.matrices.length);b.matrices.forEach((mx,i)=>mesh.setMatrixAt(i,mx));mesh.instanceMatrix.needsUpdate=true;mesh.castShadow=b.mat!==this.materials.get('roofGlass');mesh.receiveShadow=true;this.world.add(mesh)}
  for(const [color,values]of this.lineBatches){const geo=this.own(new T.BufferGeometry());geo.setAttribute('position',new T.Float32BufferAttribute(values,3));const m=new T.LineBasicMaterial({color,transparent:true,opacity:color==='#224d6d'?.36:.51,depthWrite:false,blending:T.AdditiveBlending});this.otherMaterials.add(m);this.world.add(new T.LineSegments(geo,m))}
  const span=Math.max(this.width,this.depth);this.keyLight.position.set(-span*.65,span*1.3,span*.45);const sh=this.keyLight.shadow.camera;sh.left=-span;sh.right=span;sh.top=span;sh.bottom=-span;sh.near=.1;sh.far=span*3.5;sh.updateProjectionMatrix();this.renderer.shadowMap.needsUpdate=true
  this.renderer.domElement.dataset.houseCount=String(this.barns.length);this.renderer.domElement.dataset.penCount=String(this.penCount);this.renderer.domElement.dataset.pigMarkers=String(this.pigCount);this.renderer.domElement.dataset.detailsOmitted=String(this.detailsOmitted)
  if(topologyChanged||!this.renderer.domElement.dataset.rendered)this.resetView();this.highlightSelection();this.request()
 }
 private highlightSelection(){
  this.highlight.traverse(o=>{if(o instanceof T.LineSegments){o.geometry.dispose();(o.material as T.Material).dispose()}});this.highlight.clear()
  const p=this.selection.penId?this.penShapes.find(x=>x.pen.id===this.selection.penId):undefined
  const b=this.barns.find(x=>x.house.id===this.selection.houseId)
  const q=p??b;if(!q)return
  const y=p?.pen? .46:.28
  const source=new T.BoxGeometry(q.w+.20,.09,q.d+.20);const g=new T.EdgesGeometry(source);source.dispose();const m=new T.LineBasicMaterial({color:'#a8f1ff',transparent:true,opacity:1,blending:T.AdditiveBlending});const line=new T.LineSegments(g,m);line.position.set(q.x,y,q.z);this.highlight.add(line)
 }
 private fitDistance(){const extent=Math.max(this.width,this.depth),aspect=Math.min(1.8,Math.max(.60,this.camera.aspect));return extent*(this.barns.length>1?.415:.43)/Math.tan(T.MathUtils.degToRad(this.camera.fov/2))*Math.max(.85,1.52/aspect)}
 resetView=()=>{const distance=this.fitDistance();this.controls.target.set(0,this.barns.length>1?-1.65:-.72,0);this.camera.position.copy(this.controls.target).addScaledVector(direction,distance);this.camera.near=.1;this.camera.far=Math.max(250,distance*5);this.camera.updateProjectionMatrix();this.controls.update();this.request()}
 zoom=(factor:number)=>{const v=this.camera.position.clone().sub(this.controls.target);v.setLength(clip(v.length()*factor,this.controls.minDistance,this.controls.maxDistance));this.camera.position.copy(this.controls.target).add(v);this.controls.update();this.request()}
 private resizeNow=()=>{if(this.disposed)return;const {clientWidth:w,clientHeight:h}=this.host;if(!w||!h)return;const aspect=w/h;const ratio=Math.min(window.devicePixelRatio||1,1.35,Math.sqrt(3500000/(w*h)));this.renderer.setPixelRatio(ratio);this.renderer.setSize(w,h,false);this.camera.aspect=aspect;this.camera.updateProjectionMatrix();if(Math.abs(aspect-this.previousAspect)>.28){this.previousAspect=aspect;this.resetView()}this.request()}
 private request=()=>{if(this.raf||this.disposed||!this.visible)return;this.raf=requestAnimationFrame(()=>{this.raf=0;if(this.disposed||!this.visible)return;this.renderer.render(this.scene,this.camera);this.renderer.domElement.dataset.rendered='true';this.renderer.domElement.dataset.drawCalls=String(this.renderer.info.render.calls);this.projectLabels()})}
 private projectLabels(){
  const w=this.host.clientWidth,h=this.host.clientHeight,sole=this.barns.length===1
  const labels:StageLabel[]=[]
  for(const a of this.anchors){
   if(a.kind==='pen'&&!sole&&a.houseId!==this.selection.houseId)continue
   if(a.kind==='pen'&&this.penCount>24&&a.penId!==this.selection.penId)continue
   const point=a.pos.clone().project(this.camera);if(point.z>1||point.x>1||point.x< -1||point.y>1||point.y< -1)continue
   labels.push({...a,x:(point.x+1)*w/2,y:(1-point.y)*h/2,selected:a.kind==='pen'?a.penId===this.selection.penId:a.houseId===this.selection.houseId})
  }this.labels(labels)
 }
 private pointerDown=(e:PointerEvent)=>{this.down={x:e.clientX,y:e.clientY}}
 private cancelPointer=()=>{this.down=undefined}
 private pointerUp=(e:PointerEvent)=>{const d=this.down;this.down=undefined;if(!d||Math.hypot(e.clientX-d.x,e.clientY-d.y)>5)return;const r=this.renderer.domElement.getBoundingClientRect();this.pointer.set((e.clientX-r.left)/r.width*2-1,-(e.clientY-r.top)/r.height*2+1);this.raycaster.setFromCamera(this.pointer,this.camera);const hit=this.raycaster.intersectObjects(this.pickables,false).find(x=>x.object.userData.pick);if(hit)this.choose(hit.object.userData.pick)}
 private keydown=(e:KeyboardEvent)=>{if(e.key==='Home'||e.key==='+'||e.key==='-'){e.preventDefault();if(e.key==='Home')this.resetView();else this.zoom(e.key==='+'?.85:1.15)}}
 private contextLost=(e:Event)=>{e.preventDefault();this.failed('WebGL 环境不可用，使用同一业务数据的平面图谱。')}
 setVisible(visible:boolean){this.visible=visible;if(visible)this.request()}
 dispose(){
  if(this.disposed)return;this.disposed=true;if(this.raf)cancelAnimationFrame(this.raf);this.resize.disconnect();this.controls.dispose();this.disposeWorld()
  const c=this.renderer.domElement;c.removeEventListener('pointerdown',this.pointerDown);c.removeEventListener('pointerup',this.pointerUp);c.removeEventListener('pointercancel',this.cancelPointer);c.removeEventListener('keydown',this.keydown);c.removeEventListener('webglcontextlost',this.contextLost);this.renderer.dispose();this.renderer.forceContextLoss();c.remove()
 }
}
