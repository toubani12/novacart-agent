import * as T from "three";
import {orbit,dune,studio,air,lune} from "./audio";
import {alba,prism,vega,mira,port} from "./desktop";

const models:Record<string,(model:T.Group)=>void>={
  P01:orbit,P02:dune,P03:studio,P04:air,P05:lune,
  P06:alba,P07:prism,P08:vega,P09:mira,P10:port
};
export function object(id:string){
  const model=new T.Group();
  models[id](model);
  const bounds=new T.Box3().setFromObject(model,true);
  const size=bounds.getSize(new T.Vector3());
  model.position.sub(bounds.getCenter(new T.Vector3()));
  const pivot=new T.Group();
  pivot.add(model);
  pivot.scale.setScalar(Math.min(3.42/size.x,2.74/size.y));
  return pivot;
}
export function lights(){
  const rig=new T.Group();
  rig.add(new T.HemisphereLight(0xf2f5ff,0xabc0ff,1.75));
  const key=new T.DirectionalLight(0xfff4e7,2.72);
  key.position.set(-4,6,4);
  const rim=new T.DirectionalLight(0xc5d9ff,3);
  rim.position.set(2,3,-4);
  const fill=new T.DirectionalLight(0xffffff,.91);
  fill.position.set(4,1,2);
  rig.add(key,rim,fill);
  return rig;
}
export function dispose(model:T.Object3D){
  model.traverse(mesh=>{
    if(mesh instanceof T.Mesh){
      mesh.geometry.dispose();
      mesh.material.map?.dispose();
      mesh.material.dispose();
    }
  });
}
