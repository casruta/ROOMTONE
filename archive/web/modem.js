// Audible 16-FSK. One symbol lasts 64 ms. Four candidate clock phases.
const syncWord=[2,13,4,11,3,8,14,1], period=.064;
const frequency=n=>1000+125*n;
function checksum(bytes){
  let crc=65535;
  for(const b of bytes){
    crc^=b<<8;
    for(let i=0;i<8;i++) crc=((crc<<1)^((crc&32768)?4129:0))&65535;
  }
  return crc;
}
function encodeSound(bytes,rate){
  const packet=[bytes.length,...bytes], crc=checksum(packet);
  const symbols=[0,15,0,15,...syncWord,...[...packet,crc>>8,crc&255].flatMap(b=>[b>>4,b&15])];
  const data=new Float32Array(Math.ceil((symbols.length+4)*period*rate));
  symbols.forEach((s,i)=>{
    const begin=Math.round((i+2)*period*rate), end=Math.round((i+3)*period*rate);
    for(let k=begin;k<end;k++){
      const t=(k-begin)/rate;
      data[k]=.26*Math.min(1,t/.006,(end-k)/rate/.006)*Math.sin(2*Math.PI*frequency(s)*t);
    }
  });
  return data;
}
function receiver(rate,deliver,progress){
  const step=period*rate/4, width=Math.round(step*2);
  const coeff=Array.from({length:16},(_,s)=>2*Math.cos(2*Math.PI*frequency(s)/rate));
  let tail=new Float32Array(), tick=0, offset=0;
  const clocks=Array.from({length:4},()=>[]);
  return chunk=>{
    const data=new Float32Array(tail.length+chunk.length);
    data.set(tail);data.set(chunk,tail.length);
    let start;
    while((start=Math.round(tick*step)-offset)+width<=data.length){
      const history=clocks[tick++%4];
      let best=0, runner=0, tone=-1;
      for(let s=0;s<16;s++){
        let a=0,b=0;
        const c=coeff[s];
        for(let j=start;j<start+width;j++){
          const y=data[j]+c*a-b;b=a;a=y;
        }
        const p=a*a+b*b-c*a*b;
        if(p>best){runner=best;best=p;tone=s}
        else if(p>runner)runner=p;
      }
      history.push(best>runner*1.3 && best>1e-8*width*width?tone:-1);
      if(history.length>120)history.shift();
      // Look for the header and validate the entire frame before displaying text.
      for(let i=history.length-10;i>=0;i--){
        if(history[i]!==2 || !syncWord.every((v,j)=>history[i+j]===v))continue;
        const h=history.slice(i+8), n=h[0]*16+h[1];
        if(n<1||n>48||h.includes(-1))continue;
        if(h.length<2*(n+3)){progress();break}
        if(h.length!==2*(n+3))continue;
        const bytes=[];
        for(let k=0;k<h.length;k+=2)bytes.push(h[k]*16+h[k+1]);
        if(checksum(bytes.slice(0,-2))!==bytes[n+1]*256+bytes[n+2])continue;
        let msg;
        try{msg=new TextDecoder('utf-8',{fatal:true}).decode(new Uint8Array(bytes.slice(1,n+1)))}catch{continue}
        deliver(msg);return;
      }
    }
    tail=data.slice(start);offset+=start;
  };
}
