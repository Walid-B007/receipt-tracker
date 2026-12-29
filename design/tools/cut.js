// The grey is slightly blue; white, silver and food are neutral or warm. Distance = brightness + colour cast.
const sharp=require('sharp');const names=require('./names.js');const src=require('path').join(__dirname,'../sheets/');
const only=process.argv[2].split(',').map(Number);
// See-through or bluish-grey material of its own: keep enclosed grey patches there.
const KEEP=new Set('water lollies toilet_paper tuna tin razor batteries plate_mug party garlic spice ready_meal foil butter chocolate snack_bar milk plant_milk juice soft_drink scene_backup lentils eggs cereal flour feta tofu tea insect_spray deodorant shampoo skin_cream liquid_soap vitamins soap rice baby_food cake spirits wine beer olive_oil scene_receipts'.split(' '));
// Fruit, vegetables and plants have no white or silver parts, so anything greyish around them is background.
const LOOSE=new Set([...names.slice(0,5).flat(),'plant','coffee'].filter(n=>!KEEP.has(n)&&!['mushroom','chicken','prawns','onion','salmon','lamb','beef'].includes(n)));const TIGHT=new Set(['butter','foil','lollies']);
async function sheet(no){
 const file=src+(no===16?"Stores Icons.jpeg":`Sheet ${no}.jpeg`);const {data,info}=await sharp(file).removeAlpha().raw().toBuffer({resolveWithObject:true});const W=info.width,H=info.height,N=W*H,cols=no>=15?2:3;
 const fine=await sharp(file).removeAlpha().blur(.8).raw().toBuffer(),soft=await sharp(file).removeAlpha().blur(2.2).raw().toBuffer();
 const G=32,gw=W/G,gh=H/G;let bg=new Float32Array(gw*gh*3).fill(NaN);
 for(let gy=0;gy<gh;gy++)for(let gx=0;gx<gw;gx++){let s=[0,0,0],n=0,t=0;for(let y=gy*G;y<gy*G+G;y+=2)for(let x=gx*G;x<gx*G+G;x+=2){t++;const i=(y*W+x)*3;if(Math.abs(soft[i]-217)<8&&Math.abs(soft[i+1]-221)<8&&Math.abs(soft[i+2]-225)<8&&soft[i+2]-soft[i]>4){n++;for(let k=0;k<3;k++)s[k]+=soft[i+k]}}if(n>t*.98)for(let k=0;k<3;k++)bg[(gy*gw+gx)*3+k]=s[k]/n}
 for(let miss=1;miss;){miss=0;const nb=bg.slice();for(let gy=0;gy<gh;gy++)for(let gx=0;gx<gw;gx++){const j=(gy*gw+gx)*3;if(!isNaN(bg[j]))continue;let s=[0,0,0],n=0;for(let dy=-1;dy<=1;dy++)for(let dx=-1;dx<=1;dx++){const yy=gy+dy,xx=gx+dx;if(yy<0||xx<0||yy>=gh||xx>=gw)continue;const q=(yy*gw+xx)*3;if(isNaN(bg[q]))continue;n++;for(let k=0;k<3;k++)s[k]+=bg[q+k]}if(n)for(let k=0;k<3;k++)nb[j+k]=s[k]/n;else miss++}bg=nb}
 const back=new Float32Array(N*3);for(let y=0;y<H;y++)for(let x=0;x<W;x++){const fx=Math.min(gw-1,Math.max(0,x/G-.5)),fy=Math.min(gh-1,Math.max(0,y/G-.5)),x0=fx|0,y0=fy|0,x1=Math.min(gw-1,x0+1),y1=Math.min(gh-1,y0+1),a=fx-x0,b=fy-y0;for(let k=0;k<3;k++){const v=(X,Y)=>bg[(Y*gw+X)*3+k];back[(y*W+x)*3+k]=(v(x0,y0)*(1-a)+v(x1,y0)*a)*(1-b)+(v(x0,y1)*(1-a)+v(x1,y1)*a)*b}}
 const dist=new Float32Array(N);for(let p=0;p<N;p++){const i=p*3;const lum=Math.abs((fine[i]-back[i])*.3+(fine[i+1]-back[i+1])*.59+(fine[i+2]-back[i+2])*.11);const br=Math.abs((soft[i+2]-soft[i])-(back[i+2]-back[i])),gm=Math.abs((soft[i+1]-(soft[i]+soft[i+2])/2)-(back[i+1]-(back[i]+back[i+2])/2));dist[p]=lum+1.5*br+gm}
 const cellOf=p=>Math.min(cols-1,(p%W)/(W/cols)|0)+cols*Math.min(cols-1,((p/W)|0)/(H/cols)|0);
 const limit=names[no-1].map(n=>LOOSE.has(n)?16:TIGHT.has(n)?5:n.startsWith('store')?9:7);const cellT=p=>limit[cellOf(p)];const isBg=new Uint8Array(N),q=new Int32Array(N);let h=0,t=0;const near4=(p,f)=>{const x=p%W;if(x>0)f(p-1);if(x<W-1)f(p+1);if(p>=W)f(p-W);if(p<N-W)f(p+W)};
 const push=p=>{if(!isBg[p]&&dist[p]<cellT(p)){isBg[p]=1;q[t++]=p}};for(let x=0;x<W;x++){push(x);push((H-1)*W+x)}for(let y=0;y<H;y++){push(y*W);push(y*W+W-1)}while(h<t)near4(q[h++],push);
 const seen=new Uint8Array(N);const log={};for(let s=0;s<N;s++){const name=names[no-1][cellOf(s)];const TH=name==='scene_nothing_found'?12:cellT(s);if(isBg[s]||seen[s]||dist[s]>=TH)continue;h=0;t=0;q[t++]=s;seen[s]=1;let core=0,m=0;while(h<t){const p=q[h++];if(dist[p]<3.2)core++;near4(p,r=>{if(!seen[r]&&!isBg[r]&&dist[r]<TH){seen[r]=1;q[t++]=r}})}
  const keep=KEEP.has(name);const open=LOOSE.has(name)||name==='scene_nothing_found';if(!keep&&t>=8&&(open?t<20000:core>t*.12)){for(let i=0;i<t;i++)isBg[q[i]]=1;m=1}if(t>150)(log[name]??=[]).push((m?'-':'+')+t)}
 const R=5;const near=new Uint8Array(N).fill(255);h=0;t=0;for(let p=0;p<N;p++)if(isBg[p]){near[p]=0;q[t++]=p}while(h<t){const p=q[h++],d=near[p];if(d>=R)continue;near4(p,r=>{if(near[r]===255){near[r]=d+1;q[t++]=r}})}
 const out=Buffer.alloc(N*4);const col=(p,k)=>data[p*3+k];
 for(let y=0;y<H;y++)for(let x=0;x<W;x++){const p=y*W+x,o=p*4;let a=1,c=[col(p,0),col(p,1),col(p,2)];if(isBg[p])a=0;else if(near[p]<=R){
   // Compare with the most solid pixel close by: that is the object's own colour.
   let best=p,bd=-1;for(let dy=-4;dy<=4;dy++)for(let dx=-4;dx<=4;dx++){const xx=x+dx,yy=y+dy;if(xx<0||yy<0||xx>=W||yy>=H)continue;const r=yy*W+xx;if(isBg[r])continue;const v=Math.min(dist[r],60)+Math.min(near[r],R)*4-(dx*dx+dy*dy)*.6;if(v>bd){bd=v;best=r}}
   let num=0,den=0;for(let k=0;k<3;k++){const b=back[p*3+k],f=fine[best*3+k]-b;num+=f*(c[k]-b);den+=f*f}
   a=den>150?num/den:near[p]/3;a=Math.min(1,Math.max(0,(a-.28)/.66));if(near[p]>=4&&KEEP.has(names[no-1][cellOf(p)]))a=1;
   if(a>0)for(let k=0;k<3;k++){const b=back[p*3+k];const un=Math.min(255,Math.max(0,(c[k]-(1-a)*b)/a));const w=a>=1?1:a*a;c[k]=Math.round(un*w+fine[best*3+k]*(1-w))}}
  out[o]=c[0];out[o+1]=c[1];out[o+2]=c[2];out[o+3]=Math.round(a*255)}
 const lab=new Uint8Array(N),cells=Array.from({length:cols*cols},()=>[W,H,0,0,0]);
 for(let s=0;s<N;s++){if(lab[s]||out[s*4+3]<20)continue;h=0;t=0;q[t++]=s;lab[s]=1;const b=[W,H,0,0];while(h<t){const p=q[h++],x=p%W,y=(p/W)|0;b[0]=Math.min(b[0],x);b[1]=Math.min(b[1],y);b[2]=Math.max(b[2],x);b[3]=Math.max(b[3],y);near4(p,r=>{if(!lab[r]&&out[r*4+3]>=20){lab[r]=1;q[t++]=r}})}
  if(t<900){for(let i=0;i<t;i++)out[q[i]*4+3]=0;continue}const e=cells[cellOf((((b[1]+b[3])/2|0)*W)+((b[0]+b[2])/2|0))];for(const k of[0,1])e[k]=Math.min(e[k],b[k]);for(const k of[2,3])e[k]=Math.max(e[k],b[k]);e[4]++}
 await Promise.all(cells.map(async(c,i)=>{const w=c[2]-c[0]+1,hh=c[3]-c[1]+1;await sharp(out,{raw:{width:W,height:H,channels:4}}).extract({left:c[0],top:c[1],width:w,height:hh}).png().toFile(`cut2/${names[no-1][i]}.png`)}));
 return `sheet ${no}: parts ${cells.map(c=>c[4]).join(' ')} | ${JSON.stringify(log)}`}
(async()=>{for(const n of only)console.log(await sheet(n))})()
