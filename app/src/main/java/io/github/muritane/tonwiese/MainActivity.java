package io.github.muritane.tonwiese;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.*;
import java.io.*;

public class MainActivity extends Activity {
 private final ArrayList<MediaItem> library = new ArrayList<>(), visible = new ArrayList<>();
 private final ArrayList<String> labels = new ArrayList<>();
 private MediaController controller;
 private ListenableFuture<MediaController> future;
 private TextView status, info, time, count;
 private ListView list;
 private SeekBar seek;
 private Button play, shuffle, repeat;
 private EditText search;
 private boolean dragging;
 private final Handler handler = new Handler(Looper.getMainLooper());
 private final Runnable tick = new Runnable(){ public void run(){ render(); handler.postDelayed(this,500); }};
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(Color.WHITE);return t;}
 private Button button(LinearLayout row,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());return b;}
 private LinearLayout row(LinearLayout root){LinearLayout r=new LinearLayout(this);root.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff171b19);root.setPadding(dp(16),dp(12),dp(16),dp(12));
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(16),i.getSystemWindowInsetTop()+dp(12),dp(16),i.getSystemWindowInsetBottom()+dp(12));return i;});
  root.addView(text("Tonwiese",28));
  count=text("Your offline library",14);root.addView(count);
  search=new EditText(this);search.setSingleLine(true);search.setHint("Search songs, artists, albums");root.addView(search);
  search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int d){}public void onTextChanged(CharSequence s,int a,int b,int c){filter();}public void afterTextChanged(Editable e){}});
  LinearLayout tools=row(root);button(tools,"Add files",()->pick());button(tools,"Refresh",()->permission());button(tools,"Demo tracks",()->demo());
  list=new ListView(this);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
  list.setOnItemClickListener((a,v,p,id)->startSong(p));
  status=text("Nothing playing",20);root.addView(status);
  info=text("Choose a song or add files",14);root.addView(info);
  seek=new SeekBar(this);seek.setMax(1000);root.addView(seek);
  time=text("0:00 / 0:00",14);root.addView(time);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&controller!=null&&controller.getDuration()>0)time.setText(clock(controller.getDuration()*p/1000)+" / "+clock(controller.getDuration()));}
   public void onStartTrackingTouch(SeekBar s){dragging=true;} public void onStopTrackingTouch(SeekBar s){if(controller!=null&&controller.getDuration()>0)controller.seekTo(controller.getDuration()*s.getProgress()/1000);dragging=false;}
  });
  LinearLayout controls=row(root);
  button(controls,"Previous",()->{if(controller!=null)controller.seekToPrevious();});
  play=button(controls,"Play",()->{if(controller==null){message("Player connecting");return;}if(controller.isPlaying())controller.pause();else if(controller.getMediaItemCount()>0){if(controller.getPlaybackState()==Player.STATE_ENDED)controller.seekToDefaultPosition(0);controller.play();}else if(!visible.isEmpty())startSong(0);else message("Add files or demo tracks first");});
  button(controls,"Next",()->{if(controller!=null)controller.seekToNextMediaItem();});
  LinearLayout modes=row(root);
  shuffle=button(modes,"Shuffle off",()->{if(controller!=null)controller.setShuffleModeEnabled(!controller.getShuffleModeEnabled());});
  repeat=button(modes,"Repeat off",()->{if(controller!=null)controller.setRepeatMode((controller.getRepeatMode()+1)%3);});
  setContentView(root);load();
 }
 private void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private String clock(long ms){long s=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
 private void render(){
  if(controller==null)return;
  MediaItem item=controller.getCurrentMediaItem();
  if(item!=null){status.setText(item.mediaMetadata.title);info.setText(item.mediaMetadata.artist);}
  play.setText(controller.isPlaying()?"Pause":"Play");
  shuffle.setText(controller.getShuffleModeEnabled()?"Shuffle on":"Shuffle off");
  int mode=controller.getRepeatMode();repeat.setText(mode==Player.REPEAT_MODE_ONE?"Repeat one":mode==Player.REPEAT_MODE_ALL?"Repeat all":"Repeat off");
  long d=controller.getDuration(),pos=controller.getCurrentPosition();seek.setEnabled(d>0);
  if(!dragging){seek.setProgress(d>0?(int)(1000*pos/d):0);time.setText(clock(pos)+" / "+clock(d));}
 }
 private void startSong(int p){if(controller==null){message("Player connecting");return;}if(p<0||p>=visible.size())return;controller.setMediaItems(new ArrayList<>(visible),p,0);controller.prepare();controller.play();}
 private String permissionName(){return Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;}
 private void permission(){if(checkSelfPermission(permissionName())!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{permissionName()},1);else load();}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);load();}
 private MediaItem item(Uri uri,String title,String artist,String album){return new MediaItem.Builder().setMediaId(uri.toString()).setUri(uri).setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build();}
 private void load(){
  library.clear();
  if(checkSelfPermission(permissionName())==PackageManager.PERMISSION_GRANTED){
   Uri uri=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
   try(Cursor c=getContentResolver().query(uri,new String[]{"_id","title","artist","album"},null,null,"title ASC")){
    if(c!=null)while(c.moveToNext())library.add(item(ContentUris.withAppendedId(uri,c.getLong(0)),c.getString(1),c.getString(2),c.getString(3)));
   }catch(Exception e){message("Could not read music library");}
  }
  for(String value:getPreferences(0).getStringSet("files",Collections.emptySet())){
   Uri uri=Uri.parse(value);String name=uri.getLastPathSegment();
   try(Cursor c=getContentResolver().query(uri,new String[]{"_display_name"},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}catch(Exception ignored){}
   library.add(item(uri,name,"Imported file",""));
  }
  File dir=new File(getFilesDir(),"demo");File[] files=dir.listFiles();
  if(files!=null)for(File file:files)if(file.getName().endsWith(".wav"))library.add(item(Uri.fromFile(file),file.getName().replace(".wav",""),"Tonwiese demo","Test tones"));
  library.sort(Comparator.comparing(x->String.valueOf(x.mediaMetadata.title),String.CASE_INSENSITIVE_ORDER));filter();
 }
 private void filter(){
  if(search==null||list==null)return;
  String q=search.getText().toString().toLowerCase(Locale.ROOT);visible.clear();labels.clear();
  for(MediaItem m:library){String label=m.mediaMetadata.title+" — "+m.mediaMetadata.artist;String all=label+" "+m.mediaMetadata.albumTitle;if(all.toLowerCase(Locale.ROOT).contains(q)){visible.add(m);labels.add(label);}}
  list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
  count.setText(library.isEmpty()?"No music yet. Add files or generate demo tracks.":visible.size()+" of "+library.size()+" tracks");
 }
 private void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,2);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=2||result!=RESULT_OK||data==null)return;Set<String> files=new HashSet<>(getPreferences(0).getStringSet("files",Collections.emptySet()));if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)remember(data.getClipData().getItemAt(i).getUri(),files);}else if(data.getData()!=null)remember(data.getData(),files);getPreferences(0).edit().putStringSet("files",files).apply();load();}
 private void remember(Uri uri,Set<String> files){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);files.add(uri.toString());}catch(SecurityException e){message("Could not retain file access");}}
 private void demo(){new Thread(()->{try{File dir=new File(getFilesDir(),"demo");dir.mkdirs();for(int n=0;n<3;n++)writeTone(new File(dir,"Demo "+(n+1)+".wav"),n);runOnUiThread(()->{load();message("Three generated test tracks ready");});}catch(IOException e){runOnUiThread(()->message("Could not generate demo tracks"));}}).start();}
 private void le(DataOutputStream out,int v,int bytes)throws IOException{for(int i=0;i<bytes;i++)out.writeByte(v>>(8*i));}
 private void writeTone(File file,int n)throws IOException{int rate=22050,samples=rate*18;try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))){out.writeBytes("RIFF");le(out,36+samples*2,4);out.writeBytes("WAVEfmt ");le(out,16,4);le(out,1,2);le(out,1,2);le(out,rate,4);le(out,rate*2,4);le(out,2,2);le(out,16,2);out.writeBytes("data");le(out,samples*2,4);double[] notes={261.63,329.63,392,440,523.25};for(int i=0;i<samples;i++){double t=(double)i/rate,beat=t%0.5,f=notes[((int)(t*2)+n)%notes.length];double env=Math.min(1,beat*30)*Math.exp(-beat*5);le(out,(int)(3500*env*Math.sin(2*Math.PI*f*t)),2);}}}
 @Override public void onStart(){super.onStart();final ListenableFuture<MediaController> pending=new MediaController.Builder(this,new SessionToken(this,new ComponentName(this,PlaybackService.class))).buildAsync();future=pending;pending.addListener(()->{if(future!=pending)return;try{controller=pending.get();controller.addListener(new Player.Listener(){@Override public void onPlayerError(androidx.media3.common.PlaybackException error){message("Playback failed: "+error.getErrorCodeName());}});render();}catch(Exception e){status.setText("Player unavailable");}},getMainExecutor());handler.post(tick);}
 @Override public void onStop(){handler.removeCallbacks(tick);if(future!=null)MediaController.releaseFuture(future);future=null;controller=null;super.onStop();}
}
