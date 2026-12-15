// Extracts the data block (lines between `const C=` and the first `const saved=`) from the
// previous tracker page (reference/index.html) and writes it as JSON. No DOM code is executed.
import fs from 'node:fs';
import vm from 'node:vm';
const [,, src, out] = process.argv;
const html = fs.readFileSync(src, 'utf8');
const js = html.slice(html.indexOf('<script>') + 8, html.indexOf('</script>'));
const start = js.indexOf('const C=');
const end = js.indexOf('const saved=');
const plStart = js.indexOf('const PL=');
const plEnd = js.indexOf('for(const o of OPS.concat(JR))PL.push');
const body = js.slice(start, end) + js.slice(plStart, plEnd);
const code = `(()=>{${body};return {tabs,D,NL,GD,NOTE,OPS,JR,JOBS,RC,EN,CW,MAP,PL:PL.map(p=>p.slice(0,3))};})()`;
const data = vm.runInNewContext(code, {}, { timeout: 2000 });
fs.writeFileSync(out, JSON.stringify(data, null, 1));
console.log('keys', Object.keys(data), 'tabs', Object.keys(data.tabs));
