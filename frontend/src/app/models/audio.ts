import type {Group} from "three";
import {group,disc,box,oval,tube,ring,ivory,silver,navy,blue,charcoal,woven,finish} from "./shapes";

const half=Math.PI/2;
export function orbit(p:Group){
  const cushion=finish(0x434e78,.04,.8);
  tube(p,[[-1,-.1,0],[-1,.62,0],[-.72,1.16,0],[0,1.42,0],[.72,1.16,0],[1,.62,0],[1,-.1,0]],.106,silver);
  for(const z of [-.11,0,.11]){
    tube(p,[[-1,.55,z],[-.78,1.13,z],[0,1.47,z],[.78,1.13,z],[1,.55,z]],.093,ivory);
  }
  tube(p,[[-.86,.8,0],[-.55,1.11,0],[0,1.27,0],[.55,1.11,0],[.86,.8,0]],.09,cushion).scale.z=1.6;
  for(const s of [-1,1]){
    const ear=group(p,[s*.91,-.36,0],[.06,s*half,s*.18]);
    ring(ear,.43,.158,cushion,[0,0,-.2]).scale.y=1.18;
    oval(ear,[.49,.56,.13],navy,[0,0,-.11]);
    oval(ear,[.58,.69,.245],ivory,[0,0,.032]);
    ring(ear,.475,.028,silver,[0,0,.17]).scale.y=1.18;
    oval(ear,[.464,.556,.15],finish(0xbac8e7,.49,.27),[0,0,.17]);
    ring(ear,.134,.018,blue,[0,0,.32]);
    disc(ear,.064,.016,blue,[0,0,.322],[half,0,0]);
    box(ear,[.165,.66,.16],ivory,[0,.52,.16],.07);
    disc(ear,.091,.06,silver,[0,.27,.257],[half,0,0]);
    for(let i=-1;i<2;i++)box(ear,[.057,.03,.07],blue,[i*.103,-.653,.06],.012);
  }
  p.rotation.set(.22,-.57,-.23);
}
export function dune(p:Group){
  const sand=0xe0ae78;
  disc(p,.82,1.85,woven(sand),[0,0,0]);
  for(const s of [-1,1]){
    ring(p,.757,.067,0xeac393,[0,s*.916,0],[half,0,0]);
    disc(p,.765,.11,ivory,[0,s*.937,0]);
    disc(p,.683,.028,silver,[0,s,0]);
    disc(p,.646,.03,0xfaeadb,[0,s*1.01,0]);
  }
  for(const x of [-.36,.36])box(p,[.17,.03,.036],navy,[x,1.033,0],.014);
  box(p,[.036,.03,.17],navy,[.36,1.033,0],.014);
  ring(p,.102,.018,blue,[0,1.036,0],[half,0,0]);
  box(p,[.18,.32,.06],0xffe8ca,[0,-.68,.818],.025);
  disc(p,.044,.032,blue,[0,-.66,.85],[half,0,0]);
  p.rotation.set(.59,-.21,-.26);
}
export function studio(p:Group){
  disc(p,.8,.11,charcoal,[0,-1.33,0]);
  disc(p,.765,.078,navy,[0,-1.252,0]);
  disc(p,.137,.9,silver,[0,-.78,0]);
  tube(p,[[-.56,.36,0],[-.56,-.24,0],[-.45,-.38,0],[0,-.42,0],[.45,-.38,0],[.56,-.24,0],[.56,.36,0]],.06,navy);
  const body=group(p,[0,.34,0],[-.58,0,0]);
  disc(body,.418,1.4,navy,[0,-.15,0]);
  const mesh=woven(0x929db1);
  disc(body,.43,.8,mesh,[0,.76,0]);
  oval(body,[.43,.29,.43],mesh,[0,1.16,0]);
  for(const y of [-.83,.36,.91])disc(body,.438,.047,y===.36?blue:charcoal,[0,y,0]);
  for(const s of [-1,1]){
    disc(body,.139,.26,silver,[s*.536,0,0],[0,0,half]);
    disc(body,.092,.06,charcoal,[s*.66,0,0],[0,0,half]);
  }
  disc(body,.124,.105,silver,[0,-.23,.436],[half,0,0]);
  box(body,[.03,.085,.014],navy,[0,-.17,.489]);
  disc(body,.032,.02,0x54baff,[0,.09,.417],[half,0,0]);
  p.rotation.set(.26,.65,.03);
}
export function air(p:Group){
  const lid=group(p,[0,.26,-.47],[-1.91,0,0]);
  box(lid,[2,.39,1.13],ivory,[0,0,.49],.19);
  box(lid,[1.89,.13,1.01],silver,[0,-.17,.49],.065);
  box(p,[2,.83,1.15],ivory,[0,-.23,0],.33);
  box(p,[1.93,.15,1.06],0xbfcce9,[0,.151,0],.075);
  disc(p,.042,.019,blue,[0,-.17,.57],[half,0,0]);
  for(const s of [-1,1]){
    oval(lid,[.37,.085,.35],0x8393b5,[s*.446,-.24,.52]);
    oval(p,[.405,.12,.4],navy,[s*.445,.19,0]);
    const bud=group(p,[s*.47,.311,.02],[.15,s*.53,s*.45]);
    box(bud,[.195,.54,.19],silver,[0,-.16,.18],.09);
    oval(bud,[.34,.293,.289],finish(0x526fc5,.58,.2),[0,.036,0]);
    oval(bud,[.195,.19,.055],navy,[0,.062,.248]);
    ring(bud,.116,.013,ivory,[0,.062,.301]);
    oval(bud,[.149,.154,.156],charcoal,[-s*.29,0,0]);
  }
  p.rotation.set(.51,-.49,-.1);
}
export function lune(p:Group){
  box(p,[4,.56,.59],charcoal,[0,0,0],.119);
  box(p,[3.98,.456,.13],woven(0x59637e),[0,.008,.248],.06);
  box(p,[3.73,.021,.034],0x638aff,[0,-.201,.304],.009);
  for(const x of [-1.55,1.55]){
    box(p,[.37,.08,.39],navy,[x,-.292,0],.03);
    ring(p,.149,.012,0x434c67,[x,0,.311]);
  }
  for(let i=-2;i<=2;i++)disc(p,.039,.017,silver,[i*.16,.281,0]);
  p.rotation.set(.46,-.59,-.21);
}
