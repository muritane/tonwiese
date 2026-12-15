package io.github.muritane.tonwiese;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import java.io.File;
import java.util.*;

final class MusicLibrary {
 static final class Track {
  final String id, title, artist, album, folder, path;
  final long duration, added;
  final Uri uri;
  Track(Uri uri,String title,String artist,String album,String folder,String path,long duration,long added) {
   this.uri=uri;this.id=uri.toString();this.title=clean(title,"Unknown title");
   this.artist=clean(artist,"Unknown artist");this.album=clean(album,"");
   this.folder=clean(folder,"Unknown folder");this.path=path;this.duration=duration;this.added=added;
  }
  MediaItem item(){return new MediaItem.Builder().setMediaId(id).setUri(uri)
   .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build();}
 }
 static final class Result {
  final ArrayList<Track> tracks=new ArrayList<>();
  final Map<String,String> aliases=new HashMap<>();
  final Set<String> missing=new HashSet<>();
  boolean scanFailed;
 }
 private final Context context;
 MusicLibrary(Context context){this.context=context;}
 static String permission(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
 private static String clean(String s,String fallback){return s==null||s.trim().isEmpty()||"<unknown>".equals(s)?fallback:s;}
 private static String col(Cursor c,String key){int i=c.getColumnIndex(key);return i<0||c.isNull(i)?null:c.getString(i);}
 private static long number(Cursor c,String key){int i=c.getColumnIndex(key);return i<0||c.isNull(i)?0:c.getLong(i);}
 private static String path(String p){if(p==null||p.isEmpty())return null;try{return new File(p).getCanonicalPath();}catch(Exception e){return new File(p).getAbsolutePath();}}
 private static String folder(String p){return p==null?null:new File(p).getParent();}
 private Uri mapped(Uri u){
  if("media".equals(u.getAuthority()))return u;
  if(Build.VERSION.SDK_INT>=29){try{return MediaStore.getMediaUri(context,u);}catch(Exception ignored){}}
  return null;
 }
 private String mediaKey(Uri u){
  if(u==null||!"media".equals(u.getAuthority()))return null;
  try {
   String volume=u.getPathSegments().get(0);
   if("external".equals(volume)){
    if(Build.VERSION.SDK_INT>=29)try(Cursor c=context.getContentResolver().query(u,new String[]{"volume_name"},null,null,null)){
     if(c!=null&&c.moveToFirst())volume=clean(c.getString(0),volume);
    }catch(Exception ignored){}
   }
   return volume+":"+ContentUris.parseId(u);
  }catch(Exception e){return null;}
 }
 private String documentPath(Uri u){
  try{
   if(DocumentsContract.isDocumentUri(context,u)){
    String id=DocumentsContract.getDocumentId(u);
    if("com.android.externalstorage.documents".equals(u.getAuthority())){
     int split=id.indexOf(':');if(split>=0){
      String volume=id.substring(0,split),rel=id.substring(split+1);
      return path(new File("primary".equalsIgnoreCase(volume)?Environment.getExternalStorageDirectory():new File("/storage",volume),rel).getPath());
     }
    }
    if("com.android.providers.downloads.documents".equals(u.getAuthority())&&id.startsWith("raw:"))return path(id.substring(4));
   }
  }catch(Exception ignored){}
  return null;
 }
 Result scan(Set<String> imports){
  Result out=new Result();Map<String,Track> media=new HashMap<>(),paths=new HashMap<>(),uris=new HashMap<>();
  if(context.checkSelfPermission(permission())==PackageManager.PERMISSION_GRANTED){
   Uri base=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
   ArrayList<String> columns=new ArrayList<>(Arrays.asList("_id","title","artist","album","duration","date_added","_data"));
   if(Build.VERSION.SDK_INT>=29)columns.add("volume_name");
   try(Cursor c=context.getContentResolver().query(base,columns.toArray(new String[0]),null,null,null)){
    if(c!=null)while(c.moveToNext()){
     String volume=col(c,"volume_name");
     Uri uri=ContentUris.withAppendedId(Build.VERSION.SDK_INT>=29&&volume!=null?MediaStore.Audio.Media.getContentUri(volume):base,number(c,"_id"));
     String p=path(col(c,"_data"));
     Track t=new Track(uri,col(c,"title"),col(c,"artist"),col(c,"album"),folder(p),p,number(c,"duration"),number(c,"date_added"));
     Track existing=p==null?null:paths.get(p);
     if(existing!=null){out.aliases.put(t.id,existing.id);media.put(mediaKey(uri),existing);continue;}
     out.tracks.add(t);uris.put(t.id,t);media.put(mediaKey(uri),t);if(p!=null)paths.put(p,t);
    }
   }catch(Exception e){out.scanFailed=true;}
  }
  ArrayList<String> ordered=new ArrayList<>(imports);Collections.sort(ordered);
  for(String value:ordered){
   Uri uri=Uri.parse(value);
   Track same=uris.get(value);
   Uri equivalent=mapped(uri);
   String key=mediaKey(equivalent);
   if(same==null&&key!=null)same=media.get(key);
   String p=documentPath(uri);
   if(p==null&&equivalent!=null)try(Cursor c=context.getContentResolver().query(equivalent,new String[]{"_data"},null,null,null)){
    if(c!=null&&c.moveToFirst())p=path(c.getString(0));
   }catch(Exception ignored){}
   if(same==null&&p!=null)same=paths.get(p);
   if(same!=null){out.aliases.put(value,same.id);continue;}
   String name=uri.getLastPathSegment(),title=null,artist=null,album=null;long duration=0,added=0;
   try(Cursor c=context.getContentResolver().query(uri,null,null,null,null)){
    if(c!=null&&c.moveToFirst()){
     name=clean(col(c,"_display_name"),name);
     added=number(c,"last_modified")/1000;
     if(p==null)p=path(col(c,"_data"));
    }
   }catch(Exception ignored){}
   if(p!=null&&paths.containsKey(p)){out.aliases.put(value,paths.get(p).id);continue;}
   try(android.os.ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(uri,"r")){
    if(fd==null){out.missing.add(value);continue;}
    MediaMetadataRetriever m=new MediaMetadataRetriever();
    try{
     m.setDataSource(fd.getFileDescriptor());
     title=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
     artist=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
     album=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
     String d=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
     if(d!=null)duration=Long.parseLong(d);
    }catch(Exception ignored){}finally{try{m.release();}catch(Exception ignored){}}
   }catch(Exception e){out.missing.add(value);continue;}
   Track t=new Track(uri,clean(title,name),artist,album,folder(p),p,duration,added);
   out.tracks.add(t);uris.put(t.id,t);if(key!=null)media.put(key,t);if(p!=null)paths.put(p,t);
  }
  return out;
 }
}
