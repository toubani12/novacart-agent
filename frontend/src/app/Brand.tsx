export function Mark({size=38}:{size?:number}) {
  return <svg width={size} height={size} viewBox="0 0 44 44" aria-hidden="true" fill="none">
    <path d="M5 16Q5 12 10 12H34Q39 12 39 16L41 34Q41 41 34 41H10Q3 41 3 34Z" fill="currentColor"/>
    <path d="M14 15V12a8 8 0 0 1 16 0v3" stroke="currentColor" strokeWidth="4"/>
    <path d="M22 15Q23.7 25 33 26Q23.7 27.3 22 37Q20.5 27.2 11 26Q20.5 24.7 22 15" fill="var(--spark,#fff)"/>
  </svg>
}

export function Brand() {
  return <div className="brand"><Mark/>NovaCart<span>Agent</span></div>
}

export function Artwork() {
  return <svg className="art" viewBox="0 0 600 470" aria-hidden="true" fill="none">
    <defs>
      <linearGradient id="shell" x2=".7" y2=".9">
        <stop stopColor="white"/><stop offset=".58" stopColor="#d8e7ff"/><stop offset="1" stopColor="#7195ff"/>
      </linearGradient>
      <linearGradient id="shade" x2=".95" y2=".3">
        <stop stopColor="#112689"/><stop offset="1" stopColor="#6697ff"/>
      </linearGradient>
      <linearGradient id="front" x2=".85" y2=".8">
        <stop stopColor="#c5e5ff"/><stop offset="1" stopColor="#74a2ff"/>
      </linearGradient>
      <linearGradient id="flap" x2=".4" y2="1">
        <stop stopColor="#fff"/><stop offset="1" stopColor="#a7c9ff"/>
      </linearGradient>
      <linearGradient id="pad" x2=".95" y2=".45"><stop stopColor="#122561"/><stop offset="1" stopColor="#384ba8"/></linearGradient>
      <filter id="b"><feGaussianBlur stdDeviation="14"/></filter>
      <path id="star" d="M0-22Q3-3 22 0Q3 3 0 22Q-3 3-22 0Q-3-3 0-22"/>
    </defs>
    <g transform="rotate(-20 300 235)" stroke="#b6d4ff">
      <ellipse cx="300" cy="235" rx="297" ry="130" strokeOpacity=".32"/>
      <ellipse cx="300" cy="235" rx="273" ry="109" strokeOpacity=".28" strokeDasharray="3 9"/>
      <circle cx="87" cy="145" r="5" fill="white"/><circle cx="558" cy="301" r="5" fill="#cfff9a"/>
    </g>
    <ellipse cx="313" cy="404" rx="155" ry="27" fill="#031679" opacity=".45" filter="url(#b)"/>
    <path d="M154 237L300 184 444 237 299 307Z" fill="url(#shade)"/>
    <path d="M154 237L300 184 251 149 111 194Z" fill="#8faaff"/>
    <path d="M300 184L444 237 491 188 349 145Z" fill="url(#front)"/>
    <g transform="translate(296 149) rotate(-18)">
      <path d="M-98 26C-140-161 140-161 98 26" stroke="#15228c" strokeWidth="34"/>
      <path d="M-100 16C-142-173 139-173 97 16" stroke="url(#shell)" strokeWidth="31"/>
      <path d="M-113-15C-116-147 100-152 109-24" stroke="white" opacity=".65" strokeWidth="3"/>
      <g transform="rotate(-9 -90 52)">
        <rect x="-123" y="-10" width="73" height="119" rx="36" fill="url(#pad)"/>
        <rect x="-132" y="-11" width="61" height="119" rx="30" fill="url(#shell)"/>
        <rect x="-136" y="1" width="45" height="93" rx="23" fill="#94b8ff" stroke="#fcffff" strokeWidth="2"/>
        <path d="M-116 22V-19" stroke="#fff" strokeWidth="12" strokeLinecap="round"/>
      </g>
      <g transform="rotate(11 82 47)">
        <ellipse cx="76" cy="51" rx="41" ry="62" fill="url(#pad)"/>
        <rect x="63" y="-11" width="69" height="125" rx="35" fill="url(#shell)"/>
        <rect x="78" y="-4" width="59" height="108" rx="30" fill="url(#flap)" stroke="white" strokeWidth="1.5"/>
        <use href="#star" transform="translate(106 48) scale(.68)" fill="#4164e4"/>
      </g>
    </g>
    <path d="M154 237L300 290V428L154 366Z" fill="url(#front)"/>
    <path d="M300 290L444 237V366L300 428Z" fill="#5281f5"/>
    <path d="M300 290L444 237 497 290 349 350Z" fill="#1435bb" opacity=".5"/>
    <path d="M300 290L444 237 500 274 352 331Z" fill="url(#flap)"/>
    <path d="M154 237L300 290 247 334 100 276Z" fill="url(#flap)"/>
    <path d="M154 238L300 291 444 238" stroke="#fff" strokeWidth="2"/>
    <path d="M197 342Q217 373 250 362M242 357L252 362 246 371" stroke="white" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round"/>
    <g fill="#ceff99"><use href="#star" x="455" y="87"/><use href="#star" transform="translate(102 325) scale(.68)"/></g>
    <g fill="white"><use href="#star" transform="translate(144 114) scale(.6)"/><use href="#star" transform="translate(492 115) scale(.42)"/><use href="#star" transform="translate(467 370) scale(.42)"/></g>
  </svg>
}
