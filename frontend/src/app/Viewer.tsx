"use client";
import {useEffect,useRef,useState} from "react";
import {Pause,Play,RotateCcw,RotateCw,ZoomIn,ZoomOut} from "lucide-react";
import {Product} from "./catalog";
import {Preview} from "./ProductCard";
type Controls=Awaited<ReturnType<typeof import("./models/viewer").mount>>;

export function Viewer({product:p}:{product:Product}){
  const canvas=useRef<HTMLCanvasElement>(null);
  const [controls,setControls]=useState<Controls>();
  const [moving,move]=useState(false);
  useEffect(()=>{
    const el=canvas.current!;
    const lifetime=new AbortController();
    const motion=matchMedia("(prefers-reduced-motion: reduce)");
    el.addEventListener("webglcontextlost",()=>setControls(undefined),{signal:lifetime.signal});
    const observer=new IntersectionObserver(async ([entry])=>{
      if(!entry.isIntersecting)return;
      observer.disconnect();
      const context=el.getContext("webgl2",{alpha:true,antialias:true});
      if(!context)return;
      try{
        const {mount}=await import("./models/viewer");
        if(lifetime.signal.aborted)return;
        const viewer=await mount(el,context,p.id,lifetime.signal);
        if(!viewer||lifetime.signal.aborted)return;
        function sync(){move(!motion.matches);viewer?.spin(!motion.matches)}
        motion.addEventListener("change",sync,{signal:lifetime.signal});
        sync();
        setControls(viewer);
      }catch{lifetime.abort()}
    });
    observer.observe(el);
    return ()=>{observer.disconnect();lifetime.abort()};
  },[p.id]);
  return <div className={"viewer"+(controls?" ready":"")}>
    <Preview product={p}/>
    <canvas ref={canvas} role="img" aria-label={p.name+" en 3D. Faites glisser pour tourner."}/>
    {controls&&<div className="tools">
      <button aria-label="Tourner à gauche" onClick={()=>controls.turn(-1)}><RotateCcw/></button>
      <button aria-label="Réduire" onClick={()=>controls.zoom(-1)}><ZoomOut/></button>
      <button aria-label={moving?"Suspendre la rotation":"Lancer la rotation"} onClick={()=>{controls.spin(!moving);move(!moving)}}>{moving?<Pause/>:<Play/>}</button>
      <button aria-label="Agrandir" onClick={()=>controls.zoom(1)}><ZoomIn/></button>
      <button aria-label="Tourner à droite" onClick={()=>controls.turn(1)}><RotateCw/></button>
    </div>}
  </div>;
}
