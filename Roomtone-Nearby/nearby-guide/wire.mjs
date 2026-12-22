// Web Crypto peer for the local demonstration and the Java interoperability test.
// No device interfaces, persistence or network calls.
export class Wire {
  static COMMIT=1; static READY=2; static BOTH=3; static NOTE=4; static ACK=5;
  static domain='Roomtone Note v4';
  static bytes(...blocks){
    const arrays=blocks.map(b=>typeof b==='string'?new TextEncoder().encode(b):new Uint8Array(b));
    const output=new Uint8Array(arrays.reduce((n,b)=>n+b.length,0));
    let p=0;
    for(const b of arrays){output.set(b,p);p+=b.length;}
    return output;
  }
  static async hash(...data){return new Uint8Array(await crypto.subtle.digest('SHA-256',Wire.bytes(...data)));}
  static clean(s){return s.trim().normalize('NFC').replace(/[ \t\r\n\v\f]+/g,' ');}
  static async direction(code,a,b){
    const v=(await Wire.hash(Wire.domain,[0],code,[0],Wire.clean(a).toLowerCase(),[0],Wire.clean(b).toLowerCase())).slice(0,16);
    v[6]=(v[6]&15)|128;v[8]=(v[8]&63)|128;return v;
  }
  static async commit(from,hello){return Wire.bytes([Wire.COMMIT],await Wire.hash(Wire.domain+' commit',from,hello));}
  static same(a,b){return a.length===b.length&&a.every((byte,k)=>byte===b[k]);}
  static async create(code,me,peer,seconds=15){
    if(![15,35].includes(seconds))throw Error('Unsupported message timer.');
    const w=new Wire();
    w.out=await Wire.direction(code,me,peer);
    w.in=await Wire.direction(code,peer,me);
    w.algorithm={name:'ECDH',namedCurve:'P-256'};
    const keys=await crypto.subtle.generateKey(w.algorithm,false,['deriveBits']);
    w.privateKey=keys.privateKey;
    w.hello=Wire.bytes([seconds],await crypto.subtle.exportKey('spki',keys.publicKey));
    w.commitment=await Wire.commit(w.out,w.hello);w.held=null;
    w.serial=0;w.seen=0;w.confirmed=false;
    return w;
  }
  static comesFirst(a,b){
    // The Java UUID comparator orders its two 64-bit components as signed integers.
    for(let j=0;j<16;j++){
      const mask=j%8===0?128:0;
      if(a[j]!==b[j])return (a[j]^mask)<(b[j]^mask);
    }
    throw Error('Names must be different.');
  }
  // Each side fixes the other key before showing its own. Someone in between must then guess the
  // six digits blind instead of searching for keys that make both screens agree.
  hold(other){
    if(!this.privateKey||this.held||other.length!==33||other[0]!==Wire.COMMIT||Wire.same(other,this.commitment))return false;
    this.held=other.slice();return true;
  }
  reveal(){
    if(!this.held)throw Error('Waiting for the other commitment.');
    return this.hello.slice();
  }
  async meet(other){
    if(!this.privateKey||other.length!==92||![15,35].includes(other[0])||
       other.slice(1).every((byte,k)=>byte===this.hello[k+1]))throw Error('Unexpected introduction.');
    const claim=await Wire.commit(this.in,other);
    if(this.held&&!Wire.same(this.held,claim))throw Error('The other key changed.');
    this.seconds=Math.min(this.hello[0],other[0]);
    this.peerHello=other.slice();
    const key=await crypto.subtle.importKey('spki',other.slice(1),this.algorithm,false,[]);
    const shared=new Uint8Array(await crypto.subtle.deriveBits({name:'ECDH',public:key},this.privateKey,256));
    this.held=claim;this.privateKey=null;
    const first=Wire.comesFirst(this.out,this.in);
    const left=Wire.bytes(this.out,this.hello),right=Wire.bytes(this.in,other);
    this.salt=await Wire.hash(Wire.domain,first?left:right,first?right:left);
    const base=await crypto.subtle.importKey('raw',shared,'HKDF',false,['deriveBits']);shared.fill(0);
    const derive=label=>crypto.subtle.deriveBits({name:'HKDF',hash:'SHA-256',salt:this.salt,
       info:Wire.bytes(Wire.domain+' '+label)},base,256);
    const secret=async label=>crypto.subtle.importKey('raw',await derive(label),'AES-GCM',false,['encrypt','decrypt']);
    const [low,high,digest]=await Promise.all([secret('lower to higher'),secret('higher to lower'),derive('compare')]);
    this.tx=first?low:high;this.rx=first?high:low;
    return String(new DataView(digest).getUint32(0)%1000000).padStart(6,'0');
  }
  options(h){return {name:'AES-GCM',iv:Wire.bytes(new Uint8Array(7),h),additionalData:Wire.bytes(this.salt,h),tagLength:128};}
  async seal(kind,number,s=''){
    const head=new Uint8Array(5);head[0]=kind;new DataView(head.buffer).setUint32(1,number);
    const plain=Wire.bytes(s);
    try{return Wire.bytes(head,await crypto.subtle.encrypt(this.options(head),this.tx,plain));}
    finally{plain.fill(0);}
  }
  async open(frame){
    if(frame.length<21||frame.length>181)throw Error('Incomplete note.');
    const head=frame.slice(0,5);
    const number=new DataView(head.buffer,head.byteOffset,5).getUint32(1);
    const data=new Uint8Array(await crypto.subtle.decrypt(this.options(head),this.rx,frame.slice(5)));
    try{return {kind:head[0],number,body:new TextDecoder('utf-8',{fatal:true}).decode(data)};}
    finally{data.fill(0);}
  }
  async approve(both=false){
    if(this.confirmed)throw Error('Already confirmed.');
    this.confirmed=true;
    return Wire.bytes(this.hello,await this.seal(both?Wire.BOTH:Wire.READY,0));
  }
  async checkApproval(other){
    if(other.length!==113||!this.peerHello?.every((byte,k)=>byte===other[k]))throw Error('Unknown introduction.');
    const m=await this.open(other.slice(92));
    if(![Wire.READY,Wire.BOTH].includes(m.kind)||m.number||m.body)throw Error('Wrong confirmation.');
    this.partnerConfirmed=true;
  }
  async send(text){
    if(!this.confirmed||!this.partnerConfirmed||this.serial>=65535||!text.trim()||Wire.bytes(text).length>160)throw Error('Check the note.');
    return this.seal(Wire.NOTE,65536*(++this.serial)+this.seen,text);
  }
  async receive(frame){
    if(!this.confirmed||!this.partnerConfirmed)throw Error('Check both numbers.');
    const m=await this.open(frame);
    if(m.kind!==Wire.NOTE||!m.body||(m.number>>>16)<=this.seen)throw Error('Unexpected sequence.');
    this.seen=m.number>>>16;
    return {text:m.body,receipt:await this.seal(Wire.ACK,this.seen),carried:m.number&65535};
  }
  async receipt(frame){
    const m=await this.open(frame);
    return m.kind===Wire.ACK&&m.number===this.serial&&!m.body;
  }
  end(){this.privateKey=this.tx=this.rx=this.hello=this.commitment=this.held=this.peerHello=this.salt=this.in=this.out=this.seconds=null;}
}
