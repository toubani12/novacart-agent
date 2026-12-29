import * as T from "three";
import {RoundedBoxGeometry} from "three/addons/geometries/RoundedBoxGeometry.js";

export const ivory=0xe9edf7, silver=0xa1aec6, navy=0x222941, charcoal=0x15192a, blue=0x3257e3;
type Color=number|T.Material;
type Point=[number,number,number];
export const finish=(color:number,metalness=.18,roughness=.36)=>new T.MeshStandardMaterial({color,metalness,roughness});

function place<M extends T.Object3D>(parent:T.Group,object:M,[x,y,z]:Point,angles:Point){
  parent.add(object);
  object.position.set(x,y,z);
  object.rotation.set(...angles);
  return object;
}
export function group(parent:T.Group,pos:Point,angle:Point=[0,0,0]){
  return place(parent,new T.Group(),pos,angle);
}
export function shape(parent:T.Group,geo:T.BufferGeometry,color:Color,pos:Point,angle:Point=[0,0,0]){
  const mat=typeof color==="number"?finish(color,color===silver?.62:.16):color;
  return place(parent,new T.Mesh(geo,mat),pos,angle);
}
export function box(p:T.Group,size:Point,color:Color,pos:Point,r=.05,angle:Point=[0,0,0]){
  return shape(p,new RoundedBoxGeometry(...size,3,r),color,pos,angle);
}
export function disc(p:T.Group,r:number,height:number,color:Color,pos:Point,angle:Point=[0,0,0]){
  return shape(p,new T.CylinderGeometry(r,r,height,64),color,pos,angle);
}
export function oval(p:T.Group,size:Point,color:Color,pos:Point){
  const ball=shape(p,new T.SphereGeometry(1,40,24),color,pos);
  ball.scale.set(...size);
  return ball;
}
export function ring(p:T.Group,r:number,thickness:number,color:Color,pos:Point,angle:Point=[0,0,0]){
  return shape(p,new T.TorusGeometry(r,thickness,16,64),color,pos,angle);
}
export function tube(p:T.Group,points:Point[],r:number,color:Color){
  const path=new T.CatmullRomCurve3(points.map(v=>new T.Vector3(...v)));
  return shape(p,new T.TubeGeometry(path,60,r,16,false),color,[0,0,0]);
}

// Trames de tissu et fond du moniteur entièrement procéduraux.
export function texture(screen=false){
  const size=512, bytes=new Uint8Array(size*size*4);
  for(let i=0;i<size*size;i++){
    const x=i%size, y=Math.floor(i/size);
    if(screen){
      const v=y-.58*x-50*Math.sin(.009*x+.003*y);
      const band=Math.pow(Math.cos(.012*v),16);
      const a=(1+Math.sin(.012*v))*.5;
      bytes.set([12+64*band+25*a,40+107*a+92*band,129+88*a+36*band,255],4*i);
    }else{
      const shade=145+110*Math.abs(Math.sin((x+(y%8<4?0:4))*Math.PI/8)*Math.sin(y*Math.PI/4));
      bytes.set([shade,shade,shade,255],4*i);
    }
  }
  const map=new T.DataTexture(bytes,size,size);
  map.colorSpace=T.SRGBColorSpace;
  map.magFilter=T.LinearFilter;
  map.minFilter=T.LinearMipmapLinearFilter;
  map.generateMipmaps=true;
  map.needsUpdate=true;
  return map;
}
export function woven(color:number){
  const map=texture();
  return new T.MeshStandardMaterial({color,map,bumpMap:map,bumpScale:1.6,roughness:.77});
}
