// From repo root after installing lucide-static@0.468.0 and svgpath@2.6.0 under build/art641.
const fs = require("node:fs");
const path = require("node:path");
const deps = path.resolve("build/art641/node_modules");
const svgpath = require(path.join(deps,"svgpath"));
const library = require(path.join(deps,"lucide-static/icon-nodes.json"));
const rows = fs.readFileSync(path.join(__dirname,"catalog.txt"),"utf8").trim().split(/\r?\n/);
function toPath(tag, attrs) {
  const {x=0,y=0,width=0,height=0,rx=0,cx,cy,r,x1,y1,x2,y2} =
    Object.fromEntries(Object.entries(attrs).map(([k,v])=>[k, Number(v)]));
  switch(tag){
    case "path": return attrs.d;
    case "circle": return ["M",cx-r,cy,"a",r,r,0,1,1,2*r,0,"a",r,r,0,1,1,-2*r,0,"Z"].join(" ");
    case "polygon": case "polyline": return "M"+attrs.points+(tag==="polygon"?"Z":"");
    case "line": return ["M",x1,y1,"L",x2,y2].join(" ");
    case "rect": {
      const w=x+width, h=y+height, t=Math.min(rx,height/2,width/2);
      return ["M",x+t,y,"H",w-t,"Q",w,y,w,y+t,"V",h-t,"Q",w,h,w-t,h,"H",x+t,"Q",x,h,x,h-t,"V",y+t,"Q",x,y,x+t,y,"Z"].join(" ");
    }
    default: throw Error(tag);
  }
}
function glyph(key) {
  return library[key].map(([tag,attr])=>{
    let p=svgpath(toPath(tag,attr)).abs().unshort().unarc().scale(2.75).translate(17,17).round(2);
    if(p.err) throw Error(p.err);
    p.iterate((s,i,x,y)=>{
      if(s[0]==="V") return [["L",x,s[1]]];
      if(s[0]==="H") return [["L",s[1],y]];
      if(!"MCLQZ".includes(s[0])) throw Error(s[0]);
    });
    return p.segments.flat().join(" ");
  }).join(" ");
}
const shapes=rows.map(row=>glyph(row.split("|")[0]));
if(shapes.length!==116 || new Set(shapes).size!==116) throw Error("Art set incomplete");
fs.writeFileSync(path.join(__dirname,"paths.txt"),shapes.join("\n")+"\n");
// Include the complete upstream ISC and Feather MIT notices from the checked-in license.
