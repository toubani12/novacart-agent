import {createRoot} from "@react-three/fiber";
import {OrbitControls} from "three/addons/controls/OrbitControls.js";
import {OrthographicCamera,WebGLRenderer} from "three";
import {object,lights,dispose} from "./index";

// Le canevas fourni par la fiche est aussi celui utilisé pour détecter WebGL.
export async function mount(canvas:HTMLCanvasElement,context:WebGL2RenderingContext,id:string,signal:AbortSignal){
  const renderer=new WebGLRenderer({canvas,context,alpha:true,antialias:true});
  const camera=new OrthographicCamera(-2,2,2,-2,.1,50);
  camera.position.z=8;
  const root=createRoot(canvas);
  await root.configure({gl:renderer,camera,frameloop:"demand",flat:true,dpr:[1,1.6],
    size:{width:canvas.clientWidth,height:canvas.clientHeight,top:0,left:0}});
  if(signal.aborted){root.unmount();return}
  const model=object(id);
  const store=root.render(<><primitive object={lights()}/><primitive object={model}/></>);
  const controls=new OrbitControls(camera,canvas);
  controls.enablePan=false;
  controls.autoRotateSpeed=.65;
  controls.minZoom=.77;
  controls.maxZoom=1.75;
  const draw=()=>store.getState().invalidate();
  controls.addEventListener("change",draw);
  const resize=new ResizeObserver(()=>{
    const {clientWidth:w,clientHeight:h}=canvas;
    if(!w||!h)return;
    store.getState().setSize(w,h);
    const scale=Math.min(w/4.22,h/3.65);
    camera.left=-w/2/scale; camera.right=-camera.left;
    camera.top=h/2/scale; camera.bottom=-camera.top;
    camera.updateProjectionMatrix();
    draw();
  });
  resize.observe(canvas);
  let visible=false,frame=0,last=0;
  function animate(time:number){
    if(time-last>=32){
      controls.update(Math.min(.05,(time-last)/1000));
      last=time;
    }
    frame=requestAnimationFrame(animate);
  }
  function schedule(){
    cancelAnimationFrame(frame);
    if(visible&&controls.autoRotate)frame=requestAnimationFrame(animate);
  }
  const observer=new IntersectionObserver(entries=>{visible=entries[0].isIntersecting;schedule()});
  observer.observe(canvas);
  signal.addEventListener("abort",()=>{
    cancelAnimationFrame(frame);
    resize.disconnect();
    observer.disconnect();
    controls.dispose();
    dispose(model);
    root.unmount();
    renderer.dispose();
  },{once:true});
  return {
    spin(on:boolean){controls.autoRotate=on;schedule()},
    turn(direction:number){camera.position.applyAxisAngle(camera.up,direction*.28);controls.update();draw()},
    zoom(direction:number){
      camera.zoom=Math.min(controls.maxZoom,Math.max(controls.minZoom,camera.zoom+direction*.15));
      camera.updateProjectionMatrix();draw();
    }
  };
}
