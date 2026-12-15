package io.github.muritane.tonwiese;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class PlaylistStore {
 static final class Entry {
  final String id;
  String name;
  final Set<String> tracks = new LinkedHashSet<>();
  Entry(String id,String name){this.id=id;this.name=name;}
 }
 private final SharedPreferences prefs;
 final ArrayList<Entry> entries=new ArrayList<>();
 PlaylistStore(SharedPreferences prefs){
  this.prefs=prefs;
  if(prefs.contains("playlists_v2")){
   try{
    JSONArray list=new JSONArray(prefs.getString("playlists_v2","[]"));
    for(int i=0;i<list.length();i++){
     JSONObject obj=list.getJSONObject(i);
     Entry entry=new Entry(obj.getString("id"),obj.getString("name"));
     JSONArray tracks=obj.getJSONArray("tracks");
     for(int j=0;j<tracks.length();j++)entry.tracks.add(tracks.getString(j));
     entries.add(entry);
    }
   }catch(JSONException e){throw new IllegalStateException("Cannot read saved playlists",e);}
  }else{
   Set<String> old=prefs.getStringSet("playlist",Collections.emptySet());
   if(!old.isEmpty()){Entry entry=create("My playlist");entry.tracks.addAll(old);}
   save();
  }
 }
 Entry create(String name){Entry e=new Entry(UUID.randomUUID().toString(),name);entries.add(e);return e;}
 boolean nameExists(String name,Entry except){for(Entry e:entries)if(e!=except&&e.name.equalsIgnoreCase(name))return true;return false;}
 void remap(Map<String,String> aliases){for(Entry e:entries)for(Map.Entry<String,String> alias:aliases.entrySet())if(e.tracks.remove(alias.getKey()))e.tracks.add(alias.getValue());}
 void save(){
  JSONArray array=new JSONArray();
  try{
   for(Entry e:entries){JSONObject obj=new JSONObject();obj.put("id",e.id);obj.put("name",e.name);obj.put("tracks",new JSONArray(e.tracks));array.put(obj);}
  }catch(JSONException e){throw new IllegalStateException(e);}
  prefs.edit().putString("playlists_v2",array.toString()).remove("playlist").apply();
 }
}
