"use client";
import {Assistant} from "../Assistant";
import {useShop} from "../Shop";
export default function Page(){
  return <Assistant initial={useShop().user}/>;
}
