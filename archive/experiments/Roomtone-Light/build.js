const fs=require('fs'),read=path=>fs.readFileSync(path,'utf8');
const licenses=`/* qrcode-generator, Copyright (c) 2009 Kazuhiko Arase
MIT License
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
jsQR, Apache 2.0
${read('node_modules/jsqr/LICENSE')}
*/`;
(async()=>{
const libs=await require('terser').minify(['qrcode-generator/dist/qrcode.js','jsqr/dist/jsQR.js'].map(p=>read('node_modules/'+p)).join(';'));
fs.writeFileSync('Roomtone-Light.html',read('page.html').replace('/*LIBS*/',()=>licenses+'\n'+libs.code).replace('/*OPTICAL*/',()=>read('optical.js')));
})();
