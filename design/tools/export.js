const sharp=require('sharp'),fs=require('fs');const names=require('./names.js').flat();fs.mkdirSync('webp',{recursive:true});const clear={r:0,g:0,b:0,alpha:0};
(async()=>{let sum=0;await Promise.all(names.map(async n=>{const f=`cut2/${n}.png`;const m=await sharp(f).metadata();let b;
 if(n.startsWith('scene'))b=sharp(f).resize(600,600,{fit:'inside'});
 else if(n.startsWith('store'))b=sharp(f).resize(420,420,{fit:'inside'});
 else{const S=288,fill=m.width*m.height/Math.max(m.width,m.height)**2;const k=Math.min(1,Math.max(.88,Math.sqrt(.72/fill)));const s=Math.round(S*k);const im=await sharp(f).resize(s,s,{fit:'contain',background:clear}).png().toBuffer();b=sharp(im).extend({top:(S-s)>>1,bottom:S-s-((S-s)>>1),left:(S-s)>>1,right:S-s-((S-s)>>1),background:clear})}
 const o=n.startsWith('store')||n.startsWith('scene')?n:'pic_'+n;await b.webp({quality:86,alphaQuality:95,effort:6}).toFile(`webp/${o}.webp`);sum+=fs.statSync(`webp/${o}.webp`).size}));console.log(names.length,(sum/1024|0)+' KB')})()
