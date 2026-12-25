import type { FarmHouse,FarmPen } from './model.ts'
export interface PenLayout {pen:FarmPen;houseId:string;x:number;z:number;width:number;depth:number}
export interface HouseLayout {house:FarmHouse;x:number;z:number;width:number;depth:number;pens:PenLayout[]}
export interface CampusLayout {houses:HouseLayout[];width:number;depth:number}
const compare=(a:{code:string;id:string},b:{code:string;id:string})=>a.code.localeCompare(b.code,'zh-CN',{numeric:true})||a.id.localeCompare(b.id)
const PEN_W=4.8,PEN_D=4.1,AISLE=2.4,PAD=.85,GAP=6
// A deterministic schematic: actual records, not physical measurements.
export function layoutCampus(source:FarmHouse[]):CampusLayout {
  const sorted=[...source].sort(compare)
  if(!sorted.length)return {houses:[],width:16,depth:16}
  const specs=sorted.map(h=>({
    h,pens:[...h.pens].sort(compare),
    width:Math.max(7.5,Math.ceil(h.pens.length/2)*PEN_W+2*PAD),depth:2*PEN_D+AISLE+2*PAD
  }))
  const columns=Math.min(3,Math.max(1,Math.ceil(Math.sqrt(specs.length))))
  const rows:Array<typeof specs>=[]
  for(let i=0;i<specs.length;i+=columns)rows.push(specs.slice(i,i+columns))
  const maxWidth=Math.max(...rows.map(row=>row.reduce((a,b)=>a+b.width,0)+(row.length-1)*GAP))
  const totalDepth=rows.length*specs[0]!.depth+(rows.length-1)*GAP
  const houses:HouseLayout[]=[]
  rows.forEach((row,r)=>{
    const rowWidth=row.reduce((a,b)=>a+b.width,0)+(row.length-1)*GAP
    let x=-rowWidth/2
    const z=-totalDepth/2+r*(specs[0]!.depth+GAP)+specs[0]!.depth/2
    for(const spec of row){
      const cx=x+spec.width/2
      const pens=spec.pens.map((pen,i)=>({pen,houseId:spec.h.id,
        x:cx-spec.width/2+PAD+Math.floor(i/2)*PEN_W+PEN_W/2,
        z:z+(i%2===0?1:-1)*(AISLE/2+PEN_D/2),width:PEN_W-.35,depth:PEN_D-.35}))
      houses.push({house:spec.h,x:cx,z,width:spec.width,depth:spec.depth,pens})
      x+=spec.width+GAP
    }
  })
  return {houses,width:maxWidth+5.5,depth:totalDepth+5.5}
}
