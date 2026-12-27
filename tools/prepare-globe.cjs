// Usage: node tools/prepare-globe.cjs <natural-earth-vector/geojson directory>
const fs = require("node:fs"), path = require("node:path")
const get = name => JSON.parse(fs.readFileSync(path.join(process.argv[2], name+".geojson"),"utf8")).features
const out = "app/src/main/assets/globe/"
fs.mkdirSync(out, {recursive:true})
const encode = (name,bytes) => fs.writeFileSync(out + name + ".dat", bytes)
const rings = []
for(const {geometry:g} of get("ne_50m_land")) {
    const polygons = g.type === "MultiPolygon" ? g.coordinates : [g.coordinates]
    for(const polygon of polygons) {
        for(const ring of polygon) {
            const data = Buffer.alloc(4+4*ring.length)
            data.writeInt32BE(ring.length)
            ring.forEach(([x,y],i)=>{
                data.writeInt16BE(Math.round(x*150),4+i*4)
                data.writeInt16BE(Math.round(y*150),6+i*4)
            })
            rings.push(data)
        }
    }
}
encode("land",Buffer.concat([...rings,Buffer.alloc(4)]))
const countries = get("ne_110m_admin_0_countries").map(({properties:p})=>
    [p.ISO_A2_EH,p.NAME,p.NAME_ZH || p.NAME,p.LABEL_Y,p.LABEL_X,p.POP_EST|0])
const cities = get("ne_10m_populated_places").map(({properties:p,geometry:g})=>
    [p.ISO_A2,p.NAME,p.NAME_ZH || p.NAME,g.coordinates[1],g.coordinates[0],p.POP_MAX|0])
// Small regions may be absent from the generalized 110m country layer.
const known = new Set(countries.map(row=>row[0]))
const names = new Intl.DisplayNames("en",{type:"region"})
const zh = new Intl.DisplayNames("zh-Hans",{type:"region"})
for (const [code,,,lat,lon] of [...cities].sort((a,b)=>b[5]-a[5])) {
    if (known.has(code) || !/^[A-Z]{2}$/.test(code)) continue
    known.add(code)
    countries.push([code,names.of(code),zh.of(code),lat,lon,0])
}
for(const row of countries) {
    const short = {CN:"中国", TW:"台湾", HK:"香港", MO:"澳门", KR:"韩国", GB:"英国", US:"美国", RU:"俄罗斯"}
    if (row[0] === "HK") row[1] = "Hong Kong"
    if (row[0] === "MO") row[1] = "Macau"
    if (short[row[0]]) row[2] = short[row[0]]
}
for(const row of cities) {
    if (row[0] === "DE" && row[1] === "Frankfurt") row[2] = "法兰克福"
}
for(const [key,items] of [["countries",countries],["cities",cities]]) {
    const rows=items.filter(a=>a[1] && Number.isFinite(a[3]) && Number.isFinite(a[4]))
        .sort((a,b)=>b[5]-a[5])
        .map(a=>a.map(v=>String(v).replace(/[\t\r\n]/g," ")).join("\t"))
    encode(key,Buffer.from(rows.join("\n")))
    console.log(key,rows.length)
}
