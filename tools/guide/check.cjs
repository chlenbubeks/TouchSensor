// Optional DOM checks. Run with Node 20+ and jsdom 26 available on NODE_PATH.
const {JSDOM, VirtualConsole} = require('jsdom');
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..','..');
const failures=[];
const log=new VirtualConsole();
const clicked=[];
log.on('jsdomError',e=>failures.push(e));
const dom=new JSDOM(fs.readFileSync(process.argv[2],'utf8'),{
  runScripts:'dangerously',virtualConsole:log,
  beforeParse(w){
    w.scrollTo=()=>{};
    w.matchMedia=()=>({matches:false});
    w.HTMLElement.prototype.scrollIntoView=()=>{};
    w.HTMLMediaElement.prototype.pause=()=>{};
    w.URL.createObjectURL=()=> 'blob:local';
    w.HTMLAnchorElement.prototype.click=function(){clicked.push(this.download);};
  },
});
const d=dom.window.document;
const get=sel=>d.querySelector(sel);
const all=sel=>[...d.querySelectorAll(sel)];
const hit=sel=>{assert.ok(get(sel),sel);get(sel).click();};
const find=(sel,v)=>{get(sel).value=v;get(sel).dispatchEvent(new dom.window.Event('input'));};
assert.deepEqual(failures,[]);
const packed=JSON.parse(get('#pack').textContent);
for(const [name,value] of Object.entries(packed.files)){
  const file=path.join(root,name.startsWith('SKILL')?'':name.includes('.touchsensor.')?'examples':'docs',name);
  assert.ok(fs.readFileSync(file).equals(Buffer.from(value,'base64')),name);
}
assert.equal(packed.version,'1.71.5');
assert.equal(Object.keys(packed.files).length,15);
assert.ok(packed.files['pulse-cut.touchsensor.zip']);
assert.ok(fs.readFileSync(path.join(root,'docs/north-ridge.png')).equals(Buffer.from(packed.poster,'base64')));
for(const lang of ['ru','en']){
  assert.equal(d.documentElement.lang,lang);
  assert.equal(packed.data[lang].slots,986);
  assert.equal(all('.grid article').length,10);
  hit('[data-project=pulse]');
  assert.equal(d.activeElement.dataset.file,'pulse-cut.touchsensor.zip');
  assert.equal(all('[data-file]').length,15);
  for(const a of all('[data-file]')){
    assert.ok(Object.hasOwn(packed.files,a.dataset.file));
    a.dispatchEvent(new dom.window.MouseEvent('click',{bubbles:true,cancelable:true}));
    assert.equal(clicked.at(-1),a.dataset.file);
  }
  hit('[data-guide=cut]');
  assert.equal(all('#taskList details[open]').length,13);
  assert.equal(get('#tasks').hidden,false);
  find('#taskFind','');
  hit('nav [data-page=tasks]');
  assert.equal(all('#taskList details').length,36);
  find('#taskFind','hdr');assert.equal(all('#taskList details[open]').length,1);
  find('#taskFind','');
  hit('nav [data-page=nodes]');
  hit('#clear');
  const data=packed.data[lang].nodes;
  assert.equal(all('#nodeList button').length,163);
  for(const [cat,count] of Object.entries({TOP:104,MATH:20,AUDIO:8,GEO:31})){
    hit('[data-group='+cat+']');
    assert.equal(all('#nodeList button').length,count);
    for(const n of all('#nodeList button')){
      n.click();
      const id=n.dataset.node,node=data[id];
      assert.equal(node.category,cat);
      assert.equal(get('#nodeDetail h2').textContent,node.title);
      assert.equal(get('#nodeDetail .detailsText').textContent,node.description);
      if(!node.dynamic){
        const frag=JSON.parse(get('#snippet').textContent);
        assert.equal(frag.type,id);
        if(node.values?.length)assert.deepEqual(frag.values,node.values.map(p=>p.default));
        if(node.named)for(const v of node.named)assert.equal(frag[v.field],v.default);
      }
    }
  }
  hit('#clear');
  for(const [query,id] of [['Python','MATH_PYTHON'],['Speed lines','TOP_IMPACT'],['Манга','TOP_IMPACT'],['Анимация','MATH_ANIMATION'],['XY Pad','MATH_PAD'],['pivotY','TRANSFORM'],['Audio Band','AUDIO_BAND'],['Гироскоп','MATH_GYRO'],['COMPOSITE','COMPOSITE']]){
    find('#nodeFind',query);
    assert.ok(get('[data-node="'+id+'"]'),query);
  }
  find('#nodeFind','NoSuch_00817');assert.equal(all('[data-node]').length,0);
  hit('#clear');hit('[data-node=GEO_FIELD]');hit('#language');
  assert.equal(get('#nodeList button[aria-pressed=true]').dataset.node,'GEO_FIELD');
  hit('nav [data-page=home]');
}
assert.equal(clicked.length,30);
assert.deepEqual(failures,[]);
dom.window.close();
console.log('PASS offline guide · 163 × 2 nodes, 36 × 2 workflows, search, 30 downloads, 15 byte comparisons');

