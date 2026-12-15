package io.github.muritane.tonwiese;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.*;
import android.provider.MediaStore;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.*;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.*;
public class MainActivity extends Activity {
 private final ArrayList<MediaItem> songs = new ArrayList<>();
 private final ArrayList<String> labels = new ArrayList<>();
 private MediaController controller;
 private ListenableFuture<MediaController> future;
 private TextView status;
 private ListView list;
 private SeekBar seek;
 private Button play;
 private final Handler handler = new Handler(Looper.getMainLooper());
 private final Runnable tick = new Runnable(){ public void run(){
  if(controller != null){
   MediaItem item=controller.getCurrentMediaItem();
   status.setText(item==null?"Select a song":String.valueOf(item.mediaMetadata.title));
   play.setText(controller.isPlaying()?"Pause":"Play");
   long d=controller.getDuration();
   seek.setEnabled(d>0);
   seek.setProgress(d>0?(int)(1000*controller.getCurrentPosition()/d):0);
  }
  handler.postDelayed(this,500);
 }};
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(24,32,24,24);
  TextView title=new TextView(this); title.setText("Tonwiese");title.setTextSize(28);root.addView(title);
  status=new TextView(this);status.setText("Select a song");root.addView(status);
  seek=new SeekBar(this);seek.setMax(1000);root.addView(seek);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&controller!=null&&controller.getDuration()>0)controller.seekTo(controller.getDuration()*p/1000);}
   public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
  });
  LinearLayout row=new LinearLayout(this);
  Button prev=new Button(this);prev.setText("Previous");row.addView(prev,new LinearLayout.LayoutParams(0,-2,1));
  play=new Button(this);play.setText("Play");row.addView(play,new LinearLayout.LayoutParams(0,-2,1));
  Button next=new Button(this);next.setText("Next");row.addView(next,new LinearLayout.LayoutParams(0,-2,1));root.addView(row);
  prev.setOnClickListener(v->{if(controller!=null)controller.seekToPreviousMediaItem();});
  next.setOnClickListener(v->{if(controller!=null)controller.seekToNextMediaItem();});
  play.setOnClickListener(v->{if(controller!=null){if(controller.isPlaying())controller.pause();else if(controller.getMediaItemCount()>0)controller.play();else if(!songs.isEmpty())startSong(0);}});
  Button refresh=new Button(this);refresh.setText("Refresh music");root.addView(refresh);refresh.setOnClickListener(v->permission());
  list=new ListView(this);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
  list.setOnItemClickListener((a,v,p,id)->startSong(p));permission();
 }
 private void startSong(int p){if(controller==null){Toast.makeText(this,"Player connecting",Toast.LENGTH_SHORT).show();return;}controller.setMediaItems(songs,p,0);controller.prepare();controller.play();}
 private void permission(){String p=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{p},1);else load();}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==1&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)load();else status.setText("Music access required");}
 private void load(){
  songs.clear();labels.clear();
  android.net.Uri uri=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
  try(Cursor c=getContentResolver().query(uri,new String[]{"_id","title","artist"},null,null,"title COLLATE NOCASE ASC")){
   if(c!=null)while(c.moveToNext()){
    String title=c.getString(1),artist=c.getString(2);
    songs.add(new MediaItem.Builder().setMediaId(Long.toString(c.getLong(0))).setUri(ContentUris.withAppendedId(uri,c.getLong(0))).setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist).build()).build());
    labels.add(title+" — "+artist);
   }
  }catch(SecurityException e){status.setText("Music access required");}
  list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
 }
 @Override public void onStart(){super.onStart();future=new MediaController.Builder(this,new SessionToken(this,new ComponentName(this,PlaybackService.class))).buildAsync();future.addListener(()->{try{controller=future.get();}catch(Exception e){status.setText("Player unavailable");}},getMainExecutor());handler.post(tick);}
 @Override public void onStop(){handler.removeCallbacks(tick);if(future!=null)MediaController.releaseFuture(future);controller=null;super.onStop();}
}
