const BT = String.fromCharCode(96);
function seg(d){const x=d.getDate();return x<=7?0:x<=14?1:x<=21?2:3}
function bld(today){
  const base=new Date(today.getFullYear(),today.getMonth(),1);
  const ss=seg(today); const out=[]; let n=1;
  for(let o=0;o<=13;o++){
    const md=new Date(base.getFullYear(),base.getMonth()+o,1);
    const y=md.getFullYear(), m=md.getMonth()+1;
    const last=new Date(y,m,0).getDate();
    const st=[1,8,15,22], en=[7,14,21,last];
    for(let s=0;s<4;s++){
      if(o===0&&s<ss) continue;
      out.push({year:y, label:m+"/"+st[s]+BT+m+"/"+en[s], colNo:n++});
    }
  }
  return out;
}
const p=bld(new Date(2026,11,2));
console.log("periods="+p.length);
console.log("first="+JSON.stringify(p[0]));
console.log("last="+JSON.stringify(p[p.length-1]));
const seen=new Set();
p.forEach(x=>{const s=String(x.label).split(BT)[0];const sl=s.indexOf("/");const mo=sl>0?Number(s.slice(0,sl)):0; if(mo&&x.year) seen.add(x.year+"-"+mo)});
console.log("monthCount="+seen.size);
console.log("months="+[...seen].join(","));
