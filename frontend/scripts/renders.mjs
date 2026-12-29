// À lancer depuis frontend avec Node et Chrome installés. Un seul contexte pour la série.
import {chromium} from "playwright-core";
import {readFile,writeFile,mkdir} from "node:fs/promises";
import ts from "typescript";

const browser=await chromium.launch({channel:"chrome"});
try{
  const page=await browser.newPage();
  const files = new Map([
    ["three","node_modules/three/build/three.module.js"],
    ["three.core.js","node_modules/three/build/three.core.js"],
    ["rounded","node_modules/three/examples/jsm/geometries/RoundedBoxGeometry.js"],
    ...["index","desktop","audio","shapes"].map(name=>[name,"src/app/models/"+name+".ts"])
  ]);
  await page.route("**/*",async route=>{
    const name=new URL(route.request().url()).pathname.slice(1);
    if(!name)return route.fulfill({contentType:"text/html",body:'<canvas width="768" height="640"></canvas>'});
    const path=files.get(name);
    if(!path)return route.abort();
    let body=await readFile(path,"utf8");
    if(path.endsWith(".ts"))body=ts.transpileModule(body,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2022}}).outputText;
    body=body.replaceAll(/(['"])three\1/g,'"/three"').replace("three/addons/geometries/RoundedBoxGeometry.js","/rounded");
    await route.fulfill({contentType:"text/javascript",body});
  });
  await page.goto("http://localhost/");
  const images=await page.evaluate(async()=>{
    const {object,lights,dispose}=await import("/index");
    const T=await import("/three");
    const canvas=document.querySelector("canvas");
    const renderer=new T.WebGLRenderer({canvas,antialias:true,alpha:true});
    const camera=new T.OrthographicCamera(-2.04,2.04,1.7,-1.7,.1,30);
    camera.position.z=8;
    const scene=new T.Scene();
    scene.add(lights());
    const result={};
    for(let i=1;i<=10;i++){
      const id="P"+String(i).padStart(2,"0"),model=object(id);
      scene.add(model);
      renderer.render(scene,camera);
      result[id]=canvas.toDataURL("image/webp",.94).split(",")[1];
      scene.remove(model);
      dispose(model);
    }
    renderer.dispose();
    return result;
  });
  await mkdir("public/produits",{recursive:true});
  for(const [id,bytes] of Object.entries(images))await writeFile("public/produits/"+id+".webp",Buffer.from(bytes,"base64"));
}finally{await browser.close()}
