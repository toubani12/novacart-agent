import {MeshBasicMaterial,Group} from "three";
import {group,disc,box,oval,tube,ring,ivory,silver,navy,blue,charcoal,texture,finish} from "./shapes";

const half=Math.PI/2;
export function alba(p:Group){
  tube(p,[[.7,0,-.82],[.7,0,-1.07],[.05,.12,-1.26],[-1.69,.08,-1.23],[-1.81,0,-.34]],.028,blue);
  box(p,[3.48,.235,1.56],silver,[0,0,0],.11);
  box(p,[3.44,.115,1.52],ivory,[0,.114,0],.055);
  const cap=finish(0xffffff), grey=finish(0xadbfde), accent=finish(blue);
  for(let row=0;row<6;row++){
    for(let i=0;i<14;i++){
      const space=row===5&&i===3;
      if(row===5&&i>3&&i<9)continue;
      const x=(i-6.5+(space?2.5:0))*.235,z=(row-2.5)*.242;
      const color=(row===0&&i===0)||(row===3&&i===13)||i===11&&row===5?accent:
        row===0||i===13||!i||row===5&&!space?grey:cap;
      box(p,[space?1.395:.213,.145,.216],color,[x,.229,z],.032);
      if(!space)box(p,[.05,.005,.013],silver,[x-.031,.302,z-.042],.001);
    }
  }
  p.rotation.set(.95,.46,.17);
}
export function prism(p:Group){
  disc(p,.722,.072,silver,[0,-1.22,0]).scale.z=.82;
  box(p,[.26,1.21,.148],silver,[0,-.63,-.16],.06);
  box(p,[3.4,1.953,.127],charcoal,[0,.345,0],.058);
  box(p,[3.305,1.81,.02],new MeshBasicMaterial({map:texture(true)}),[0,.37,.066],.009);
  disc(p,.018,.014,blue,[0,-.59,.066],[half,0,0]);
  box(p,[2,.8,.166],navy,[0,.179,-.102],.08);
  p.rotation.set(.2,.62,.027);
}
export function vega(p:Group){
  oval(p,[.789,.305,1.28],navy,[0,-.182,0]);
  oval(p,[.81,.576,1.327],ivory,[0,.059,0]);
  for(const s of [-1,1]){
    oval(p,[.414,.26,.667],0xd6dff5,[s*.327,.251,-.538]);
    box(p,[.052,.08,.31],silver,[s*.804,.026,-.188],.024);
  }
  tube(p,[[0,.638,-.005],[0,.564,-.66],[0,.418,-1.039],[0,.225,-1.27]],.016,navy);
  box(p,[.193,.078,.55],navy,[0,.571,-.46],.038,[.26,0,0]);
  disc(p,.198,.151,blue,[0,.529,-.46],[0,0,half]);
  for(let i=0;i<24;i++){
    const a=i*Math.PI/12;
    box(p,[.148,.015,.014],0x799bff,[0,.529+.195*Math.cos(a),-.46+.195*Math.sin(a)],.005,[a,0,0]);
  }
  ring(p,.132,.019,blue,[0,.583,.566],[half-.19,0,0]);
  p.rotation.set(.66,-.91,.16);
}
export function mira(p:Group){
  const lens=group(p,[0,.39,0],[-.08,0,0]);
  disc(lens,.643,1.24,navy,[0,0,0],[half,0,0]);
  for(const z of [-.54,.46,.58])ring(lens,.626,.031,z===.46?silver:charcoal,[0,0,z]);
  disc(lens,.535,.1,charcoal,[0,0,.631],[half,0,0]);
  for(const [radius,z,color] of [[.441,.689,blue],[.389,.71,silver],[.331,.716,navy]]){
    ring(lens,radius,.022,color,[0,0,z]);
  }
  oval(lens,[.315,.315,.095],finish(0x242459,.54,.09),[0,0,.698]);
  oval(lens,[.069,.079,.01],0x9baffc,[-.129,.116,.778]);
  box(lens,[.38,.084,.18],charcoal,[0,.644,.37],.041);
  disc(lens,.038,.033,0x5cf6ce,[.52,0,.65],[half,0,0]);
  tube(p,[[0,.37,-.56],[0,.3,-1.14],[.44,-.38,-1.3],[.94,-.71,-1.27]],.035,navy);
  box(p,[.597,.467,.385],silver,[0,-.37,0],.072);
  box(p,[1.12,.18,.895],navy,[0,-.605,0],.075);
  box(p,[1.12,.166,.921],charcoal,[0,-.934,-.13],.063,[.51,0,0]);
  p.rotation.set(.31,-.72,.11);
}
export function port(p:Group){
  box(p,[3.42,.566,1.23],silver,[0,0,0],.2);
  box(p,[.042,.454,1.006],navy,[1.699,0,0],.02);
  for(const [i,x] of [-1.05,-.342,.444,1.18].entries()){
    const w=i===2?.533:.413;
    box(p,[w,.173,.052],charcoal,[x,0,.607],.023);
    box(p,[w-.046,.051,.029],i<2?blue:silver,[x,.033,.633],.012);
  }
  for(const z of [-.21,.21])box(p,[.032,.08,.299],charcoal,[1.731,0,z],.016);
  tube(p,[[-1.65,0,0],[-2.13,.05,0],[-2.27,.08,-.82],[-1.72,.086,-1.16],[-.65,0,-1.16]],.06,navy);
  box(p,[.56,.221,.307],silver,[-.57,0,-1.16],.073);
  box(p,[.267,.118,.216],navy,[-.179,0,-1.16],.042);
  disc(p,.044,.028,blue,[-1.25,.282,.196]);
  p.rotation.set(.593,-.52,-.164);
}
