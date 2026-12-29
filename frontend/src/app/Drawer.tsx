import {useEffect,useRef,ReactNode} from "react";
import {X} from "lucide-react";
export function Drawer({title,close,children}:{title:string;close:()=>void;children:ReactNode}){
  const dialog=useRef<HTMLDialogElement>(null);
  useEffect(()=>{
    const el=dialog.current!;
    el.showModal();
    return ()=>el.close();
  },[]);
  return <dialog ref={dialog} aria-label={title} onCancel={close}
    onClick={e=>{if(e.target===e.currentTarget)close()}}>
    <div className="drawer">
      <div className="line"><h2>{title}</h2><button className="icon" aria-label="Fermer" onClick={close}><X/></button></div>
      {children}
    </div>
  </dialog>;
}
