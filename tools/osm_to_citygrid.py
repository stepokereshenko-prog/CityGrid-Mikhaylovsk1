#!/usr/bin/env python3
"""Convert an OSM XML extract into CityGrid city JSON (ways + multipolygon relations).

Geometry is projected into a local metric grid. This does not invent building heights
or elevation; those are kept as metadata / supplied by a separate DEM pipeline.
"""
from __future__ import annotations
import argparse, json, math, xml.etree.ElementTree as ET
from pathlib import Path

EARTH_RADIUS = 6378137.0
DEFAULT_LAT, DEFAULT_LON = 45.1310, 42.0270


def project(lat, lon, lat0, lon0, scale):
    x = math.radians(lon-lon0) * EARTH_RADIUS * math.cos(math.radians(lat0))
    z = -math.radians(lat-lat0) * EARTH_RADIUS
    return [round(x*scale, 2), round(z*scale, 2)]


def tags_of(element):
    return {t.attrib['k']: t.attrib['v'] for t in element.findall('tag')
            if 'k' in t.attrib and 'v' in t.attrib}


def feature_kind(tags):
    if 'building' in tags: return 'building'
    if 'highway' in tags: return 'road'
    if tags.get('leisure') in ('park','garden','playground') or tags.get('landuse') in ('grass','forest','recreation_ground'): return 'green_area'
    if tags.get('natural') == 'water' or 'waterway' in tags or tags.get('landuse') == 'reservoir': return 'water'
    if tags.get('boundary') == 'administrative' and tags.get('admin_level'): return 'city_boundary'
    return None


def stitch_rings(member_ways):
    """Join relation member-way node chains into closed rings, retaining node ids."""
    chains = [list(refs) for refs in member_ways if len(refs) >= 2]
    rings = []
    while chains:
        chain = chains.pop(0)
        changed = True
        while changed and chain[0] != chain[-1]:
            changed = False
            for i, other in enumerate(chains):
                if chain[-1] == other[0]: chain.extend(other[1:])
                elif chain[-1] == other[-1]: chain.extend(reversed(other[:-1]))
                elif chain[0] == other[-1]: chain = other[:-1] + chain
                elif chain[0] == other[0]: chain = list(reversed(other[1:])) + chain
                else: continue
                chains.pop(i); changed = True; break
        if len(chain) >= 4 and chain[0] == chain[-1]: rings.append(chain)
    return rings


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('input', type=Path); ap.add_argument('output', type=Path)
    ap.add_argument('--center-lat', type=float, default=DEFAULT_LAT)
    ap.add_argument('--center-lon', type=float, default=DEFAULT_LON)
    ap.add_argument('--blocks-per-meter', type=float, default=0.5)
    args = ap.parse_args()
    if args.blocks_per_meter <= 0: ap.error('--blocks-per-meter must be positive')

    root = ET.parse(args.input).getroot()
    nodes = {n.attrib['id']:(float(n.attrib['lat']),float(n.attrib['lon'])) for n in root.findall('node') if 'id' in n.attrib}
    ways = {w.attrib['id']:w for w in root.findall('way') if 'id' in w.attrib}
    features=[]; counts={'buildings':0,'roads':0,'green_areas':0,'water':0,'city_boundaries':0,'relations':0,'skipped':0,'missing_node_refs':0}
    successful_relation_member_way_ids=set()

    def coords_for_refs(refs):
        out=[]
        for ref in refs:
            ll=nodes.get(ref)
            if ll is None: return None
            out.append(project(ll[0],ll[1],args.center_lat,args.center_lon,args.blocks_per_meter))
        return out

    # Linear features and closed way polygons. Relation member ways are handled below
    # as a single feature to avoid double-rendering multipolygon areas.
    for wid, way in ways.items():
        tags=tags_of(way); kind=feature_kind(tags)
        if not kind: continue
        refs=[n.attrib.get('ref') for n in way.findall('nd')]
        if len(refs)<2: counts['skipped']+=1; continue
        closed=len(refs)>=4 and refs[0]==refs[-1]
        if closed and kind in ('building','green_area','water'):
            # Keep closed standalone area ways; relation members will be filtered below.
            pass
        coords=coords_for_refs(refs)
        if coords is None: counts['missing_node_refs']+=1; counts['skipped']+=1; continue
        height=None
        raw=tags.get('height')
        if raw:
            try: height=round(float(raw.lower().replace(' m','').strip())*args.blocks_per_meter,2)
            except ValueError: pass
        try: levels=int(float(tags.get('building:levels','')))
        except ValueError: levels=None
        features.append({'osm_type':'way','osm_id':wid,'kind':kind,'name':tags.get('name'),'tags':tags,
                         'geometry':coords,'closed':closed,'height_blocks':height,'levels':levels})
        if kind != 'city_boundary': counts[{'building':'buildings','road':'roads','green_area':'green_areas','water':'water'}[kind]]+=1

    # Relations: multipolygon/boundary area geometry. Outer and inner rings stay separate.
    for rel in root.findall('relation'):
        tags=tags_of(rel)
        kind=feature_kind(tags)
        if not kind or tags.get('type') not in ('multipolygon','boundary'): continue
        members={'outer':[],'inner':[]}
        missing_member_way=False
        for m in rel.findall('member'):
            if m.attrib.get('type')!='way': continue
            role=m.attrib.get('role','outer')
            if role not in members: continue
            wid=m.attrib.get('ref'); way=ways.get(wid)
            if way is None:
                missing_member_way=True
                continue
            refs=[n.attrib.get('ref') for n in way.findall('nd')]
            members[role].append(refs)
        polygons=[]; missing=missing_member_way
        for role, chains in members.items():
            for ring in stitch_rings(chains):
                coords=coords_for_refs(ring)
                if coords is None: missing=True
                else: polygons.append({'role':role,'geometry':coords})
        if not polygons or missing:
            counts['skipped']+=1; continue
        features.append({'osm_type':'relation','osm_id':rel.attrib.get('id'),'kind':kind,'name':tags.get('name'),
                         'tags':tags,'polygons':polygons,'closed':True,'height_blocks':None,'levels':None})
        successful_relation_member_way_ids.update(
            m.attrib.get('ref') for m in rel.findall('member')
            if m.attrib.get('type') == 'way' and m.attrib.get('role', 'outer') in ('outer', 'inner')
            and m.attrib.get('ref') in ways
        )
        counts['relations']+=1
        if kind == 'city_boundary': counts['city_boundaries']+=1
        else: counts[{'building':'buildings','road':'roads','green_area':'green_areas','water':'water'}[kind]]+=1

    if successful_relation_member_way_ids:
        features = [f for f in features if not (f['osm_type']=='way' and f['osm_id'] in successful_relation_member_way_ids)]
        counts.update({'buildings':0,'roads':0,'green_areas':0,'water':0})
        for f in features:
            if f['kind'] in ('building','road','green_area','water'):
                counts[{'building':'buildings','road':'roads','green_area':'green_areas','water':'water'}[f['kind']]] += 1

    payload={'schema':'citygrid.city.v1','city':'Mikhaylovsk','city_local_name':'Михайловск',
      'region':'Shpakovsky Municipal District, Stavropol Krai, Russia','source':'OpenStreetMap contributors',
      'license':'ODbL-1.0; retain attribution and comply with share-alike obligations',
      'projection':{'type':'local_equirectangular','center_lat':args.center_lat,'center_lon':args.center_lon,
        'blocks_per_meter':args.blocks_per_meter,'minecraft_origin':'X=0,Z=0 at projection centre',
        'note':'Z increases southward; X increases eastward.'},'counts':counts,'features':features,
      'limitations':['OSM completeness and building height tags vary; unknown heights require estimation/review.',
        'Relation rings are stitched from member ways; complex broken relations are skipped and counted. Administrative boundary relations are retained for clipping.',
        'This output is plan geometry only. Real terrain requires a separate georeferenced DEM grid.',
        'This importer does not yet feed the Forge chunk generator; Java-side region streaming remains a separate milestone.']}
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.write_text(json.dumps(payload,ensure_ascii=False,separators=(',',':')),encoding='utf-8')
    print(json.dumps({'output':str(args.output),'features':len(features),'counts':counts},ensure_ascii=False,indent=2))

if __name__=='__main__': main()
