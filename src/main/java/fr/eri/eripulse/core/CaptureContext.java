package fr.eri.eripulse.core;

import java.util.*;

/** Bounded, allowlisted context, captured only while a capture is active. No file paths or player identities. */
public final class CaptureContext {
    private static final int MOD_LIMIT=2048, MARK_LIMIT=128, CHANGE_LIMIT=256;
    private static final Set<String> SETTINGS=Set.of("renderDistance","simulationDistance","maxFps","vsync","particles","graphicsMode","entityDistanceScaling","biomeBlendRadius","mipmapLevels","serverViewDistance","serverSimulationDistance","difficulty","randomTickSpeed");
    public record ModVersion(String id,String version){}
    private List<ModVersion> mods=List.of();
    private boolean modsObserved, settingsObserved;
    private int modsOmitted, markerOmitted, changesOmitted;
    private final Map<String,Object> initial=new TreeMap<>(), current=new TreeMap<>();
    private final List<Map<String,Object>> markers=new ArrayList<>(),changes=new ArrayList<>();
    public synchronized void mods(Collection<ModVersion> seen){
        if(modsObserved||seen==null)return;modsObserved=true;var unique=new TreeMap<String,String>();
        for(var m:seen){if(m==null||m.id()==null||!m.id().matches("[a-z][a-z0-9_]{0,63}")||m.version()==null||m.version().isBlank()||m.version().length()>160||m.version().chars().anyMatch(Character::isISOControl)){modsOmitted++;continue;}if(unique.containsKey(m.id())){modsOmitted++;continue;}if(unique.size()>=MOD_LIMIT){modsOmitted++;continue;}unique.put(m.id(),m.version());}
        mods=unique.entrySet().stream().map(e->new ModVersion(e.getKey(),e.getValue())).toList();
    }
    public synchronized void settings(double atMs,Map<String,?> observed){
        if(!Double.isFinite(atMs)||atMs<0||observed==null)return;var safe=new TreeMap<String,Object>();
        for(var e:observed.entrySet()){if(!SETTINGS.contains(e.getKey()))continue;Object v=e.getValue();if(v instanceof Boolean||v instanceof String s&&s.matches("[A-Za-z0-9_]{1,48}")||v instanceof Number n&&Double.isFinite(n.doubleValue()))safe.put(e.getKey(),v);}
        if(safe.isEmpty())return;
        if(!settingsObserved){settingsObserved=true;initial.putAll(safe);current.putAll(safe);return;}
        for(var e:safe.entrySet()){String k=e.getKey();Object value=e.getValue(),before=current.put(k,value);if(Objects.equals(before,value))continue;if(changes.size()>=CHANGE_LIMIT){changesOmitted++;continue;}var row=new LinkedHashMap<String,Object>();row.put("atMs",atMs);row.put("key",k);row.put("before",before);row.put("after",value);changes.add(row);}
    }
    public synchronized boolean mark(double atMs,String text){
        if(!Double.isFinite(atMs)||atMs<0||text==null)return false;
        String label=text.strip();if(label.isEmpty()||label.length()>120||label.chars().anyMatch(Character::isISOControl))return false;
        if(markers.size()>=MARK_LIMIT){markerOmitted++;return false;}markers.add(Map.of("atMs",atMs,"label",label));return true;
    }
    public synchronized Map<String,Object> report(){
        var out=new LinkedHashMap<String,Object>();out.put("schema",1);out.put("scope","LOADED_MOD_METADATA_ALLOWLIST_SETTINGS_MANUAL_LOCAL_MARKERS");out.put("modsObserved",modsObserved);out.put("mods",mods.stream().map(m->Map.of("id",m.id(),"version",m.version())).toList());out.put("modsOmitted",modsOmitted);out.put("settingsObserved",settingsObserved);out.put("initialSettings",new TreeMap<>(initial));out.put("lastSettings",new TreeMap<>(current));out.put("settingChanges",List.copyOf(changes));out.put("settingChangesOmitted",changesOmitted);out.put("markers",List.copyOf(markers));out.put("markersOmitted",markerOmitted);return out;
    }
}