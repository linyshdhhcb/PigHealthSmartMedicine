import * as THREE from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'
import { layoutCampus, type CampusLayout, type HouseLayout, type PenLayout } from './layout'
import { markerBudget, penStockLabel, penTone, toneMeta, type FarmHouse, type FarmSelection, type PenTone } from './model'

export interface SceneLabel {id:string;kind:'house'|'pen';name:string;meta:string;tone:PenTone|'house';x:number;y:number;selected:boolean}
interface LabelAnchor extends Omit<SceneLabel,'x'|'y'|'selected'> {position:THREE.Vector3;houseId:string}
interface InstanceGroup {geometry:THREE.BufferGeometry;material:THREE.Material;matrices:THREE.Matrix4[]}
const direction=new THREE.Vector3(.31,1.16,1.24).normalize()
const materials={
  ground:'#cbded0',side:'#8aa693',apron:'#e5e7db',base:'#9cabac',floor:'#f2eee1',
  wall:'#e3e4d9',roof:'#318a81',roofEdge:'#236d65',steel:'#748b8c',post:'#4b696b',
  aisle:'#d5dcd7',gate:'#a5b9b5',stripe:'#faf8e8',tree:'#709f81',trunk:'#916d50',
  pig:'#e7a5a4',pigLight:'#f1b9b0',pigSnout:'#c97e81',pigDark:'#8f575c',eye:'#543f43'
}
type MatKey=keyof typeof materials|PenTone
export class FarmScene {
  private scene=new THREE.Scene()
  private camera=new THREE.OrthographicCamera(-10,10,10,-10,.1,1500)
  private renderer:THREE.WebGLRenderer
  private controls:OrbitControls
  private world=new THREE.Group()
  private highlight=new THREE.Group()
  private light=new THREE.DirectionalLight(0xfff5df,2.35)
  private geometries=new Set<THREE.BufferGeometry>()
  private materialSet=new Set<THREE.Material>()
  private mats=new Map<MatKey,THREE.MeshStandardMaterial>()
  private boxGeo!:THREE.BoxGeometry
  private sphereGeo!:THREE.SphereGeometry
  private coneGeo!:THREE.ConeGeometry
  private batches=new Map<string,InstanceGroup>()
  private pickables:THREE.Object3D[]=[]
  private anchors:LabelAnchor[]=[]
  private campus:CampusLayout={houses:[],width:16,depth:16}
  private selection:FarmSelection={kind:'farm'}
  private raf=0
  private disposed=false
  private visible=true
  private resize:ResizeObserver
  private down?:{x:number;y:number}
  private hoveredPen=''
  private lastWidth=0
  private lastHeight=0
  private fitHeight=24
  private pigMarkers=0
  private layoutKey=''
  private raycaster=new THREE.Raycaster()
  private pointer=new THREE.Vector2()
  private selectionMat?:THREE.MeshBasicMaterial
  constructor(private host:HTMLElement,private onSelect:(selection:FarmSelection)=>void,
    private onLabels:(labels:SceneLabel[])=>void,private onFailure:(reason:string)=>void){
    this.renderer=new THREE.WebGLRenderer({antialias:true,powerPreference:'high-performance',alpha:false})
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio||1,1.5))
    this.renderer.outputColorSpace=THREE.SRGBColorSpace
    this.renderer.shadowMap.enabled=true
    this.renderer.shadowMap.type=THREE.PCFShadowMap
    this.renderer.shadowMap.autoUpdate=false
    this.renderer.setClearColor('#eaf1ec')
    const canvas=this.renderer.domElement
    canvas.tabIndex=0;canvas.dataset.sceneRenderer='threejs'
    canvas.setAttribute('aria-label','三维智慧猪场，鼠标拖动旋转、滚轮缩放，方向键平移，Home 重置；也可用场舍栏位列表选择')
    canvas.style.display='block';canvas.style.width='100%';canvas.style.height='100%';canvas.style.touchAction='none'
    this.host.appendChild(canvas)
    this.scene.background=new THREE.Color('#eaf1ec')
    this.scene.add(this.world,this.highlight,new THREE.HemisphereLight(0xfcfff9,0xa7b8a6,2.0))
    this.light.castShadow=true
    this.light.shadow.mapSize.set(2048,2048);this.light.shadow.normalBias=.035;this.light.shadow.bias=-.00018
    this.scene.add(this.light,this.light.target)
    this.controls=new OrbitControls(this.camera,canvas)
    this.controls.enableDamping=false;this.controls.enablePan=true;this.controls.screenSpacePanning=true
    this.controls.minPolarAngle=.12;this.controls.maxPolarAngle=Math.PI*.48
    this.controls.minZoom=.45;this.controls.maxZoom=4.5
    this.controls.rotateSpeed=.7;this.controls.zoomSpeed=.9;this.controls.panSpeed=.85
    this.controls.addEventListener('change',this.request)
    canvas.addEventListener('pointerdown',this.pointerDown)
    canvas.addEventListener('pointerup',this.pointerUp)
    canvas.addEventListener('pointermove',this.pointerMove)
    canvas.addEventListener('pointerleave',this.pointerLeave)
    canvas.addEventListener('pointercancel',this.cancelPointer)
    canvas.addEventListener('keydown',this.keyboard)
    canvas.addEventListener('webglcontextlost',this.contextLost)
    this.resize=new ResizeObserver(()=>this.resizeCanvas())
    this.resize.observe(host)
    this.resizeCanvas()
  }
  private own<T extends THREE.BufferGeometry>(geo:T):T{this.geometries.add(geo);return geo}
  private mat(key:MatKey){
    let m=this.mats.get(key)
    if(!m){
      const color=key in toneMeta?toneMeta[key as PenTone].surface:materials[key as keyof typeof materials]
      m=new THREE.MeshStandardMaterial({color,roughness:.83,metalness:(key==='steel'||key==='post') ? .05 : 0,flatShading:true})
      this.mats.set(key,m);this.materialSet.add(m)
    }
    return m
  }
  private instance(group:string,geo:THREE.BufferGeometry,mat:THREE.Material,x:number,y:number,z:number,sx:number,sy:number,sz:number,
    rotation?:THREE.Euler,root?:THREE.Matrix4){
    let batch=this.batches.get(group)
    if(!batch){batch={geometry:geo,material:mat,matrices:[]};this.batches.set(group,batch)}
    const mx=new THREE.Matrix4().compose(new THREE.Vector3(x,y,z),
      new THREE.Quaternion().setFromEuler(rotation??new THREE.Euler()),new THREE.Vector3(sx,sy,sz))
    if(root)mx.premultiply(root)
    batch.matrices.push(mx)
  }
  private block(key:MatKey,x:number,y:number,z:number,w:number,h:number,d:number,rot?:THREE.Euler,root?:THREE.Matrix4){
    this.instance('box-'+key,this.boxGeo,this.mat(key),x,y,z,w,h,d,rot,root)
  }
  private pickFloor(key:MatKey,x:number,y:number,z:number,w:number,h:number,d:number,selection:FarmSelection){
    const mesh=new THREE.Mesh(this.boxGeo,this.mat(key));mesh.position.set(x,y,z);mesh.scale.set(w,h,d)
    mesh.receiveShadow=true;mesh.userData.selection=selection
    this.world.add(mesh);this.pickables.push(mesh)
  }
  private buildGround(){
    const {width,depth}=this.campus
    this.block('side',0,-.35,0,width,.55,depth)
    this.block('ground',0,-.04,0,width,.12,depth)
    // Schematic landscaping stays outside actual barn footprints, not data.
    for(const [x,z]of [[-width/2+1.8,-depth/2+1.8],[width/2-1.8,-depth/2+1.8],[-width/2+1.8,depth/2-1.8],[width/2-1.8,depth/2-1.8]]){
      this.block('trunk',x!,.45,z!,.26,.92,.26)
      this.instance('tree',this.coneGeo,this.mat('tree'),x!,1.43,z!,1.02,1.85,1.02)
    }
  }
  private fence(p:PenLayout){
    const {x,z,width:w,depth:d}=p
    const edgeX=w/2,edgeZ=d/2
    for(const xx of [-edgeX,edgeX])for(const zz of [-edgeZ,edgeZ])
      this.block('post',x+xx,.55,z+zz,.13,.96,.13)
    for(const y of [.43,.83]){
      for(const xx of [-edgeX,edgeX])this.block('steel',x+xx,y,z,.09,.075,d)
      const aisleSide=z>this.campus.houses.find(h=>h.house.id===p.houseId)!.z?-1:1
      this.block('steel',x,y,z-aisleSide*edgeZ,w,.075,.09)
      // Gate seam faces central walkway, without adding a fictitious pen.
      this.block('gate',x-w*.27,y,z+aisleSide*edgeZ,w*.43,.075,.09)
      this.block('gate',x+w*.27,y,z+aisleSide*edgeZ,w*.43,.075,.09)
    }
  }
  private pig(x:number,z:number,yaw:number){
    const root=new THREE.Matrix4().compose(new THREE.Vector3(x,.08,z),new THREE.Quaternion().setFromAxisAngle(new THREE.Vector3(0,1,0),yaw),new THREE.Vector3(.88,.88,.88))
    const sphere=(key:MatKey,xx:number,yy:number,zz:number,sx:number,sy:number,sz:number)=>this.instance('pig-sphere-'+key,this.sphereGeo,this.mat(key),xx,yy,zz,sx,sy,sz,undefined,root)
    sphere('pig',-.15,.57,0,.64,.38,.37)
    sphere('pigLight',.43,.57,0,.36,.34,.32)
    sphere('pigSnout',.73,.51,0,.18,.18,.23)
    for(const side of [-1,1]){
      this.instance('pig-ear',this.coneGeo,this.mat('pigLight'),.40,.91,side*.19,.14,.30,.14,new THREE.Euler(side*.29,0,-.18),root)
      sphere('eye',.52,.66,side*.275,.047,.047,.047)
      sphere('pigDark',.84,.53,side*.075,.024,.031,.027)
      for(const xx of [-.48,.28])this.block('pigSnout',xx,.22,side*.245,.14,.37,.14,undefined,root)
    }
    this.block('pigSnout',-.76,.65,0,.2,.07,.08,new THREE.Euler(0,0,.56),root)
  }
  private house(h:HouseLayout,markers:Map<string,number>){
    const {x,z,width:w,depth:d}=h
    const disabled=h.house.status==='DISABLED'
    this.block('apron',x,.02,z,w+1.5,.15,d+1.5)
    this.block('base',x,.11,z,w+.28,.24,d+.28)
    this.pickFloor(disabled?'disabled':'floor',x,.25,z,w,.12,d,{kind:'house',id:h.house.id})
    this.block('aisle',x,.325,z,w-.55,.035,2.1)
    // Low walls and rear canopy leave the original pen arrangement visible.
    this.block('wall',x,.95,z-d/2+.08,w,.16+1.42,.18)
    this.block('roofEdge',x,1.83,z-d/2+.08,w,.10,.20)
    for(const side of [-1,1]){
      this.block('wall',x+side*(w/2-.07),.65,z,.14,.92,d)
      // A tall structural column at each rear corner.
      this.block('roofEdge',x+side*(w/2-.12),1.35,z-d/2+.27,.21,2.23,.21)
    }
    this.block('roof',x,2.19,z-d/2+.46,w+.44,.14,1.5,new THREE.Euler(-.22,0,0))
    this.block('roofEdge',x,2.17,z-d/2+1.18,w+.45,.13,.12,new THREE.Euler(-.22,0,0))
    // Open gabled support frames indicate the barn envelope without a roof
    // hiding real pens. No decorative structure is treated as business data.
    const rafter=Math.hypot(d/2,1.0),angle=Math.atan2(1,d/2)
    for(const side of [-1,1]){
      const end=x+side*(w/2-.12)
      this.block('roofEdge',end,1.07,z+d/2-.20,.16,1.9,.16)
      this.block('roofEdge',end,2.35,z+d/4,.12,.12,rafter,new THREE.Euler(angle,0,0))
      this.block('roofEdge',end,2.35,z-d/4,.12,.12,rafter,new THREE.Euler(-angle,0,0))
    }
    this.block('roofEdge',x,2.87,z,w,.10,.12)
    // Front foundation edge remains intentionally low (schematic cutaway).
    this.block('base',x,.36,z+d/2-.05,w,.16,.15)
    for(const side of [-1,1]){
      this.block('post',x+side*(w/2-.22),.86,z-1.07,.17,1.18,.17)
      this.block('post',x+side*(w/2-.22),.86,z+1.07,.17,1.18,.17)
    }
    this.anchors.push({id:h.house.id,kind:'house',houseId:h.house.id,name:h.house.name,
      meta:h.house.stockCount+' 头 · '+h.pens.length+' 栏'+(h.house.activeIncidentCount?' · '+h.house.activeIncidentCount+' 异常':''),tone:h.house.activeIncidentCount?'alert':'house',position:new THREE.Vector3(x,2.7,z-d/2)})
    for(const p of h.pens){
      const tone=penTone(p.pen)
      this.pickFloor(tone,p.x,.365,p.z,p.width,.09,p.depth,{kind:'pen',id:p.pen.id})
      this.fence(p)
      // Each occupied pen can show up to six representative animals, never a
      // fabricated individual headcount. Exact numbers are independent labels.
      const count=markers.get(p.pen.id)??0
      for(let i=0;i<count;i++){
        const xx=p.x+(i%3-1)*p.width*.26,zz=p.z+(Math.floor(i/3)-.5)*p.depth*.43
        this.pig(xx,zz,(i%2?-.55:.34)+(p.pen.code.length%3)*.07)
      }
      this.pigMarkers+=count
      if(p.pen.activeIncidentCount){
        // A small amber status post, not a sensor or measured device.
        this.block('alert',p.x+p.width/2-.28,.80,p.z+p.depth/2-.24,.3,.95,.3)
      }
      this.anchors.push({id:p.pen.id,kind:'pen',houseId:h.house.id,name:p.pen.code,meta:penStockLabel(p.pen)+(p.pen.activeIncidentCount?' · '+p.pen.activeIncidentCount+' 异常':''),tone,position:new THREE.Vector3(p.x,.7,p.z+p.depth*.42)})
    }
  }
  private disposeWorld(){
    this.world.traverse(o=>{if(o instanceof THREE.InstancedMesh)o.dispose()})
    this.world.clear();this.highlight.clear()
    for(const g of this.geometries)g.dispose()
    for(const m of this.materialSet)m.dispose()
    this.geometries.clear();this.materialSet.clear();this.mats.clear();this.batches.clear()
    this.pickables=[];this.anchors=[];this.selectionMat=undefined;this.hoveredPen=''
  }
  update(houses:FarmHouse[],selection:FarmSelection){
    if(this.disposed)return
    const layout=this.campus=layoutCampus(houses)
    const nextKey=layout.houses.map(h=>h.house.id+':'+h.pens.map(p=>p.pen.id).join(',')).join('|')
    const reset=nextKey!==this.layoutKey
    this.layoutKey=nextKey
    this.disposeWorld()
    this.boxGeo=this.own(new THREE.BoxGeometry(1,1,1))
    this.sphereGeo=this.own(new THREE.SphereGeometry(1,12,8))
    this.coneGeo=this.own(new THREE.ConeGeometry(1,1,7))
    this.pigMarkers=0
    this.buildGround()
    const markers=markerBudget(layout.houses.map(h=>h.house))
    for(const h of layout.houses)this.house(h,markers)
    for(const batch of this.batches.values()){
      const mesh=new THREE.InstancedMesh(batch.geometry,batch.material,batch.matrices.length)
      batch.matrices.forEach((mx,i)=>mesh.setMatrixAt(i,mx));mesh.instanceMatrix.needsUpdate=true
      mesh.castShadow=true;mesh.receiveShadow=true
      this.world.add(mesh)
    }
    const span=Math.max(layout.width,layout.depth)
    this.light.position.set(-span*.6,span*1.15,span*.35)
    const sh=this.light.shadow.camera;sh.left=-span;sh.right=span;sh.top=span;sh.bottom=-span;sh.near=.2;sh.far=span*3;sh.updateProjectionMatrix()
    this.renderer.shadowMap.needsUpdate=true
    this.renderer.domElement.dataset.pigMarkers=String(this.pigMarkers)
    this.renderer.domElement.dataset.houseCount=String(layout.houses.length)
    this.renderer.domElement.dataset.penCount=String(layout.houses.reduce((n,h)=>n+h.pens.length,0))
    this.setSelection(selection)
    if(reset)this.reset()
    this.request()
  }
  setSelection(selection:FarmSelection){
    this.selection=selection
    this.highlight.clear()
    if(selection.kind!=='farm'){
      const h=this.campus.houses.find(h=>selection.kind==='house'?h.house.id===selection.id:h.pens.some(p=>p.pen.id===selection.id))
      const item=selection.kind==='house'?h:h?.pens.find(p=>p.pen.id===selection.id)
      if(item){
        if(!this.selectionMat){this.selectionMat=new THREE.MeshBasicMaterial({color:'#007c60'});this.materialSet.add(this.selectionMat)}
        const y=selection.kind==='house'?.44:.45,t=.11
        for(const [x,z,w,d]of [[item.x,item.z-item.depth/2,item.width,t],[item.x,item.z+item.depth/2,item.width,t],[item.x-item.width/2,item.z,t,item.depth],[item.x+item.width/2,item.z,t,item.depth]]){
          const m=new THREE.Mesh(this.boxGeo,this.selectionMat);m.position.set(x!,y,z!);m.scale.set(w!,t,d!);this.highlight.add(m)
        }
      }
    }
    this.request()
  }
  private resizeCanvas(){
    if(this.disposed)return
    const width=Math.max(1,this.host.clientWidth),height=Math.max(1,this.host.clientHeight)
    if(width===this.lastWidth&&height===this.lastHeight)return
    const oldAspect=this.lastHeight?this.lastWidth/this.lastHeight:0
    this.lastWidth=width;this.lastHeight=height;this.renderer.setSize(width,height,false)
    const aspect=width/height
    this.camera.left=-this.fitHeight*aspect/2;this.camera.right=this.fitHeight*aspect/2
    this.camera.top=this.fitHeight/2;this.camera.bottom=-this.fitHeight/2;this.camera.updateProjectionMatrix()
    if(this.campus.houses.length&&oldAspect&&Math.abs(oldAspect-aspect)>.12){this.reset();if(this.selection.kind!=='farm')this.focus(this.selection)}
    this.request()
  }
  reset(top=false){
    if(this.disposed)return
    const aspect=(this.lastWidth||1)/(this.lastHeight||1)
    const diagonal=Math.hypot(this.campus.width,this.campus.depth)
    const offset=(top?new THREE.Vector3(.001,1,.001).normalize():direction).clone().multiplyScalar(Math.max(28,diagonal*1.6))
    this.controls.target.set(0,.5,0);this.camera.position.copy(this.controls.target).add(offset)
    this.camera.lookAt(this.controls.target);this.camera.updateMatrixWorld(true)
    const points:THREE.Vector3[]=[]
    for(const x of [-this.campus.width/2,this.campus.width/2])for(const z of [-this.campus.depth/2,this.campus.depth/2])
      for(const y of [-.55,3.2])points.push(new THREE.Vector3(x,y,z).applyMatrix4(this.camera.matrixWorldInverse))
    const extent=new THREE.Box3().setFromPoints(points),projected=extent.getSize(new THREE.Vector3())
    this.fitHeight=Math.max(11,projected.y*1.10,projected.x/aspect*1.12)
    this.camera.zoom=1
    this.camera.left=-this.fitHeight*aspect/2;this.camera.right=this.fitHeight*aspect/2;this.camera.top=this.fitHeight/2;this.camera.bottom=-this.fitHeight/2
    this.camera.updateProjectionMatrix();this.controls.update();this.request()
  }
  zoom(delta:number){
    this.camera.zoom=THREE.MathUtils.clamp(this.camera.zoom*delta,this.controls.minZoom,this.controls.maxZoom)
    this.camera.updateProjectionMatrix();this.controls.update();this.request()
  }
  focus(selection:FarmSelection){
    if(selection.kind==='farm'){this.reset();return}
    const h=this.campus.houses.find(h=>selection.kind==='house'?h.house.id===selection.id:h.pens.some(p=>p.pen.id===selection.id))
    const item=selection.kind==='house'?h:h?.pens.find(p=>p.pen.id===selection.id)
    if(!item)return
    const target=new THREE.Vector3(item.x,.5,item.z),delta=target.clone().sub(this.controls.target)
    this.controls.target.copy(target);this.camera.position.add(delta)
    const span=Math.max(item.width,item.depth)*2.1
    this.camera.zoom=THREE.MathUtils.clamp(this.fitHeight/span,.8,this.controls.maxZoom)
    this.camera.updateProjectionMatrix();this.controls.update();this.request()
  }
  setPan(pan:boolean){
    this.controls.mouseButtons.LEFT=pan?THREE.MOUSE.PAN:THREE.MOUSE.ROTATE
    this.controls.touches.ONE=pan?THREE.TOUCH.PAN:THREE.TOUCH.ROTATE
  }
  setVisible(visible:boolean){this.visible=visible;if(visible)this.request()}
  private pointerDown=(e:PointerEvent)=>{if(e.button===0)this.down={x:e.clientX,y:e.clientY}}
  private cancelPointer=()=>{this.down=undefined}
  private pointerLeave=()=>{if(this.hoveredPen){this.hoveredPen='';this.projectLabels()}}
  private pointerMove=(e:PointerEvent)=>{
    if(this.down||this.disposed||e.pointerType==='touch')return
    const r=this.renderer.domElement.getBoundingClientRect()
    this.pointer.set((e.clientX-r.left)/r.width*2-1,-(e.clientY-r.top)/r.height*2+1)
    this.raycaster.setFromCamera(this.pointer,this.camera)
    const hit=this.raycaster.intersectObjects(this.pickables,false)[0]?.object.userData.selection as FarmSelection|undefined
    const next=hit?.kind==='pen'?hit.id:''
    if(next!==this.hoveredPen){this.hoveredPen=next;this.renderer.domElement.style.cursor=next?'pointer':'grab';this.projectLabels()}
  }
  private pointerUp=(e:PointerEvent)=>{
    if(!this.down)return
    const start=this.down;this.down=undefined
    if(Math.hypot(e.clientX-start.x,e.clientY-start.y)>5)return
    const r=this.renderer.domElement.getBoundingClientRect()
    this.pointer.set((e.clientX-r.left)/r.width*2-1,-(e.clientY-r.top)/r.height*2+1)
    this.raycaster.setFromCamera(this.pointer,this.camera)
    const hit=this.raycaster.intersectObjects(this.pickables,false)[0]
    this.onSelect(hit?hit.object.userData.selection as FarmSelection:{kind:'farm'})
  }
  private keyboard=(e:KeyboardEvent)=>{
    if(e.key==='Home'){e.preventDefault();this.reset();return}
    if(e.key==='+'||e.key==='='){e.preventDefault();this.zoom(1.2);return}
    if(e.key==='-'){e.preventDefault();this.zoom(1/1.2);return}
    if(!['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].includes(e.key))return
    e.preventDefault()
    const horizontal=new THREE.Vector3(1,0,0).applyQuaternion(this.camera.quaternion);horizontal.y=0;horizontal.normalize()
    const forward=new THREE.Vector3(0,0,-1).applyQuaternion(this.camera.quaternion);forward.y=0;forward.normalize()
    const delta=(e.key==='ArrowLeft'?horizontal.multiplyScalar(-1):e.key==='ArrowRight'?horizontal:e.key==='ArrowUp'?forward:forward.multiplyScalar(-1)).multiplyScalar(1.5/this.camera.zoom)
    this.camera.position.add(delta);this.controls.target.add(delta);this.controls.update();this.request()
  }
  private contextLost=(e:Event)=>{e.preventDefault();if(!this.disposed)this.onFailure('三维图形上下文已中断，可切换平面视图。')}
  private request=()=>{
    if(this.disposed||!this.visible||this.raf)return
    this.raf=requestAnimationFrame(()=>{
      this.raf=0;if(this.disposed||!this.visible)return
      try{
        this.renderer.render(this.scene,this.camera)
        this.renderer.domElement.dataset.rendered='true'
        this.renderer.domElement.dataset.drawCalls=String(this.renderer.info.render.calls)
        this.projectLabels()
      }catch{this.onFailure('三维图形渲染失败，可切换平面视图。')}
    })
  }
  private projectLabels(){
    const selectedHouse=this.selection.kind==='house'?this.selection.id:this.selection.kind==='pen'?this.campus.houses.find(h=>h.pens.some(p=>p.pen.id===(this.selection as {id:string}).id))?.house.id:undefined
    const visible:SceneLabel[]=[]
    for(const a of this.anchors){
      const selected=this.selection.kind===a.kind&&this.selection.id===a.id
      if(a.kind==='pen'&&!selected&&a.id!==this.hoveredPen&&!(this.selection.kind==='house'&&selectedHouse===a.houseId&&this.camera.zoom>=1.4))continue
      if(a.kind==='house'&&this.campus.houses.length>18&&!selected&&a.tone!=='alert')continue
      const p=a.position.clone().project(this.camera)
      if(p.z < -1||p.z>1||Math.abs(p.x)>.95||Math.abs(p.y)>.95)continue
      visible.push({id:a.id,kind:a.kind,name:a.name,meta:a.meta,tone:a.tone,x:(p.x*.5+.5)*this.lastWidth,y:(-.5*p.y+.5)*this.lastHeight,selected})
    }
    this.onLabels(visible.slice(0,55))
  }
  dispose(){
    if(this.disposed)return
    this.disposed=true
    if(this.raf)cancelAnimationFrame(this.raf)
    this.resize.disconnect();this.controls.removeEventListener('change',this.request);this.controls.dispose()
    const canvas=this.renderer.domElement
    canvas.removeEventListener('pointerdown',this.pointerDown);canvas.removeEventListener('pointerup',this.pointerUp);canvas.removeEventListener('pointercancel',this.cancelPointer);canvas.removeEventListener('pointermove',this.pointerMove);canvas.removeEventListener('pointerleave',this.pointerLeave)
    canvas.removeEventListener('keydown',this.keyboard);canvas.removeEventListener('webglcontextlost',this.contextLost)
    this.disposeWorld();this.light.shadow.map?.dispose();this.renderer.dispose();this.renderer.forceContextLoss()
    canvas.remove();this.onLabels([])
  }
}
