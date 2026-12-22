const {encodeSound,receiver}=Function(require('fs').readFileSync('modem.js','utf8')+';return {encodeSound,receiver}')();
let passes=0;
for(const rate of [44100,48000]) for(const phrase of ['A','Hello 🌐', '1234567890abcdef'.repeat(3)])for(const delay of [0,.004,.008,.012,.031,.065,.080]){
 const data=encodeSound(new TextEncoder().encode(phrase),rate),signal=new Float32Array(data.length+Math.floor(delay*rate));
 signal.set(data,Math.floor(rate*delay));
 for(let i=signal.length-1;i>=0;i--)signal[i]+=.2*(signal[i-430]||0)+.02*(Math.random()-.5);
 let result;
 const feed=receiver(rate,s=>result=s,()=>{});
 for(let i=0;i<signal.length&&!result;i+=4096)feed(signal.slice(i,i+4096));
 if(result!==phrase)throw Error([rate,phrase,delay,result].join('/'));
 passes++;
}
console.log(passes,'audio round trips passed')
