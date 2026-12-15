package io.github.muritane.tonwiese;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
 private final ArrayList<MusicLibrary.Track> library=new ArrayList<>(),visible=new ArrayList<>();
 private final Set<String> selected=new HashSet<>();
 private PlaylistStore playlists;
 private PlaylistStore.Entry activePlaylist, addingTo;
 private final ArrayList<PlaylistStore.Entry> visiblePlaylists=new ArrayList<>();
 private LinearLayout sorts, tools, playlistTools;
 private Button importButton, refreshButton, backButton, removeButton;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private int scanGeneration;
 private boolean playlistTab, selecting, descending, dragging;
 private int sortIndex;
 private MediaController controller;
 private ListenableFuture<MediaController> future;
 private TextView status, info, time, count;
 private ListView list;
 private SeekBar seek;
 private Button play, shuffle, repeat, sleep, allTab, savedTab, edit, apply, order;
 private EditText search;
 private SharedPreferences timer;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final Runnable tick=new Runnable(){public void run(){render();handler.postDelayed(this,500);}};
 private static final String[] SORT={"Name","Artist","Album","Duration","Date added / modified","Folder"};
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(Color.WHITE);return t;}
 private Button button(LinearLayout row,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());return b;}
 private LinearLayout row(LinearLayout root){LinearLayout r=new LinearLayout(this);root.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  timer=getSharedPreferences(PlaybackService.TIMER,MODE_PRIVATE);
  playlists=new PlaylistStore(getPreferences(0));
  sortIndex=Math.max(0,Math.min(SORT.length-1,getPreferences(0).getInt("sort",0)));
  descending=getPreferences(0).getBoolean("descending",false);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff171b19);
  root.setPadding(dp(16),dp(12),dp(16),dp(12));
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(16),i.getSystemWindowInsetTop()+dp(12),dp(16),i.getSystemWindowInsetBottom()+dp(12));return i;});
  root.addView(text("Tonwiese",25));
  LinearLayout tabs=row(root);
  allTab=button(tabs,"All songs",()->switchTab(false));
  savedTab=button(tabs,"Playlists",()->switchTab(true));
  search=new EditText(this);search.setSingleLine(true);search.setHint("Search title, artist, album, folder");root.addView(search);
  search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int d){}public void onTextChanged(CharSequence s,int a,int b,int c){filter();}public void afterTextChanged(Editable e){}});
  sorts=row(root);
  Spinner sort=new Spinner(this);
  sort.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,SORT));
  sorts.addView(sort,new LinearLayout.LayoutParams(0,-2,2));
  sort.setSelection(sortIndex);
  sort.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View v,int pos,long id){sortIndex=pos;saveSort();filter();}public void onNothingSelected(AdapterView<?> a){}});
  order=button(sorts,descending?"Descending":"Ascending",()->{descending=!descending;order.setText(descending?"Descending":"Ascending");saveSort();filter();});
  tools=row(root);
  importButton=button(tools,"Add files",this::pick);refreshButton=button(tools,"Refresh",this::permission);
  edit=button(tools,"Select",this::toggleSelect);
  playlistTools=row(root);
  backButton=button(playlistTools,"Back to playlists",()->switchTab(true));
  removeButton=button(playlistTools,"Remove songs",()->{selecting=true;selected.clear();filter();});
  LinearLayout selection=row(root);
  apply=button(selection,"Add selected",this::applySelection);
  count=text("Loading library…",13);root.addView(count);
  list=new ListView(this);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
  list.setOnItemClickListener((a,v,p,id)->{
   if(showingPlaylists()){if(p<visiblePlaylists.size())openPlaylist(visiblePlaylists.get(p));return;}
   if(p>=visible.size())return;
   if(selecting){String key=visible.get(p).id;if(!selected.add(key))selected.remove(key);updateSelection();}
   else startSong(p);
  });
  list.setOnItemLongClickListener((a,v,p,id)->{
   if(showingPlaylists()){if(p<visiblePlaylists.size())managePlaylist(visiblePlaylists.get(p));return true;}
   if(p>=visible.size()||selecting)return true;
   MusicLibrary.Track t=visible.get(p);
   if(activePlaylist!=null&&playlistTab){
    new AlertDialog.Builder(this).setTitle(t.title).setItems(new String[]{"Remove from "+activePlaylist.name,"Add to another playlist"},(d,w)->{
     if(w==0){activePlaylist.tracks.remove(t.id);playlists.save();filter();}
     else choosePlaylist(Collections.singleton(t.id));
    }).show();
   }else choosePlaylist(Collections.singleton(t.id));
   return true;
  });
  status=text("Nothing playing",19);root.addView(status);
  info=text("Choose a song",13);root.addView(info);
  seek=new SeekBar(this);seek.setMax(1000);root.addView(seek);
  time=text("0:00 / 0:00",13);root.addView(time);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&controller!=null&&controller.getDuration()>0)time.setText(clock(controller.getDuration()*p/1000)+" / "+clock(controller.getDuration()));}
   public void onStartTrackingTouch(SeekBar s){dragging=true;} public void onStopTrackingTouch(SeekBar s){if(controller!=null&&controller.getDuration()>0)controller.seekTo(controller.getDuration()*s.getProgress()/1000);dragging=false;}
  });
  LinearLayout controls=row(root);
  button(controls,"Previous",()->{if(controller!=null)controller.seekToPrevious();});
  play=button(controls,"Play",()->{if(controller==null){message("Player connecting");return;}if(controller.getPlayWhenReady())controller.pause();else if(controller.getMediaItemCount()>0){if(controller.getPlaybackState()==Player.STATE_ENDED)controller.seekToDefaultPosition(0);controller.play();}else if(!visible.isEmpty()&&!selecting)startSong(0);else message("Choose a song first");});
  button(controls,"Next",()->{if(controller!=null)controller.seekToNextMediaItem();});
  LinearLayout modes=row(root);
  shuffle=button(modes,"Shuffle off",()->{if(controller!=null)controller.setShuffleModeEnabled(!controller.getShuffleModeEnabled());});
  repeat=button(modes,"Repeat off",()->{if(controller!=null)controller.setRepeatMode((controller.getRepeatMode()+1)%3);});
  sleep=button(modes,"Sleep off",this::sleepDialog);
  setContentView(root);
  // Only remove files generated by earlier Tonwiese versions in private storage.
  File demo=new File(getFilesDir(),"demo");File[] generated=demo.listFiles();
  if(generated!=null)for(File file:generated)if(file.getName().matches("Demo [123]\\.wav"))file.delete();
  demo.delete();
  filter();load();
 }
 private void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private String clock(long ms){long s=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
 private void saveSort(){getPreferences(0).edit().putInt("sort",sortIndex).putBoolean("descending",descending).apply();}
 private boolean showingPlaylists(){return playlistTab&&activePlaylist==null;}
 private void switchTab(boolean saved){playlistTab=saved;activePlaylist=null;addingTo=null;selecting=false;selected.clear();search.setText("");filter();}
 private void openPlaylist(PlaylistStore.Entry entry){playlistTab=true;activePlaylist=entry;addingTo=null;selecting=false;selected.clear();search.setText("");filter();}
 private void toggleSelect(){
  if(showingPlaylists()){nameDialog(null,Collections.emptySet());return;}
  if(selecting){if(addingTo!=null){openPlaylist(addingTo);return;}selecting=false;selected.clear();filter();return;}
  if(playlistTab&&activePlaylist!=null){addingTo=activePlaylist;playlistTab=false;activePlaylist=null;}
  selecting=true;selected.clear();search.setText("");filter();
 }
 private void applySelection(){
  if(selected.isEmpty())return;
  Set<String> songs=new HashSet<>(selected);
  if(addingTo!=null){PlaylistStore.Entry target=addingTo;target.tracks.addAll(songs);playlists.save();openPlaylist(target);}
  else if(playlistTab&&activePlaylist!=null){activePlaylist.tracks.removeAll(songs);playlists.save();selecting=false;selected.clear();filter();}
  else choosePlaylist(songs);
 }
 private void choosePlaylist(Set<String> songs){
  ArrayList<PlaylistStore.Entry> choices=new ArrayList<>(playlists.entries);
  String[] names=new String[choices.size()+1];
  for(int i=0;i<choices.size();i++)names[i]=choices.get(i).name;
  names[choices.size()]="+ New playlist";
  new AlertDialog.Builder(this).setTitle("Add to playlist").setItems(names,(d,w)->{
   if(w==choices.size()){nameDialog(null,songs);return;}
   PlaylistStore.Entry e=choices.get(w);e.tracks.addAll(songs);playlists.save();
   selecting=false;selected.clear();filter();message("Added to "+e.name);
  }).setNegativeButton("Cancel",null).show();
 }
 private void nameDialog(PlaylistStore.Entry existing,Set<String> songs){
  EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Playlist name");if(existing!=null)input.setText(existing.name);
  AlertDialog d=new AlertDialog.Builder(this).setTitle(existing==null?"New playlist":"Rename playlist").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
  d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
   String name=input.getText().toString().trim();
   if(name.isEmpty()||playlists.nameExists(name,existing)){input.setError(name.isEmpty()?"Enter a name":"Name already used");return;}
   PlaylistStore.Entry e=existing==null?playlists.create(name):existing;e.name=name;e.tracks.addAll(songs);playlists.save();d.dismiss();
   if(existing==null&&songs.isEmpty())openPlaylist(e);else{selecting=false;selected.clear();filter();}
  }));d.show();
 }
 private void managePlaylist(PlaylistStore.Entry entry){
  new AlertDialog.Builder(this).setTitle(entry.name).setItems(new String[]{"Rename","Delete playlist"},(d,w)->{
   if(w==0)nameDialog(entry,Collections.emptySet());
   else new AlertDialog.Builder(this).setTitle("Delete "+entry.name+"?").setMessage("Music files and other playlists will not be deleted.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(x,y)->{playlists.entries.remove(entry);playlists.save();switchTab(true);}).show();
  }).show();
 }
 private void updateSelection(){
  edit.setText(showingPlaylists()?"New playlist":selecting?"Cancel":playlistTab?"Add songs":"Select");
  apply.setVisibility(selecting?View.VISIBLE:View.GONE);
  apply.setText((playlistTab?"Remove ":"Add ")+selected.size()+" selected");
  apply.setEnabled(!selected.isEmpty());
 }
 private void render(){
  long deadline=timer.getLong(PlaybackService.DEADLINE,0);
  sleep.setText(timer.getBoolean(PlaybackService.WAITING,false)?"Finish song":deadline>0?"Sleep "+clock(deadline-SystemClock.elapsedRealtime()):"Sleep off");
  if(controller==null)return;
  MediaItem item=controller.getCurrentMediaItem();
  if(item!=null){status.setText(item.mediaMetadata.title);info.setText(item.mediaMetadata.artist);}
  play.setText(controller.getPlayWhenReady()?"Pause":"Play");
  shuffle.setText(controller.getShuffleModeEnabled()?"Shuffle on":"Shuffle off");
  int mode=controller.getRepeatMode();repeat.setText(mode==Player.REPEAT_MODE_ONE?"Repeat one":mode==Player.REPEAT_MODE_ALL?"Repeat all":"Repeat off");
  long d=controller.getDuration(),pos=controller.getCurrentPosition();seek.setEnabled(d>0);
  if(!dragging){seek.setProgress(d>0?(int)(1000*pos/d):0);time.setText(clock(pos)+" / "+clock(d));}
 }
 private void sleepDialog(){
  if(controller==null){message("Player connecting");return;}
  LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(20),dp(8),dp(20),dp(8));
  RadioGroup options=new RadioGroup(this);String[] choices={"Off","10 minutes","15 minutes","30 minutes","Custom minutes"};
  long deadline=timer.getLong(PlaybackService.DEADLINE,0);int checked=deadline>0?4:0;
  for(int i=0;i<choices.length;i++){RadioButton b=new RadioButton(this);b.setId(100+i);b.setText(choices[i]);options.addView(b);}
  options.check(100+checked);box.addView(options);
  EditText custom=new EditText(this);custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);custom.setHint("1–1440 minutes");custom.setText(deadline>0?Long.toString(Math.max(1,(deadline-SystemClock.elapsedRealtime()+59999)/60000)):"20");box.addView(custom);
  CheckBox finish=new CheckBox(this);finish.setText("Play until current song ends");finish.setChecked(timer.getBoolean(PlaybackService.FINISH,false));box.addView(finish);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Sleep timer").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();
  dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
   int choice=options.getCheckedRadioButtonId()-100;int minutes=choice==1?10:choice==2?15:choice==3?30:0;
   if(choice==4){try{minutes=Integer.parseInt(custom.getText().toString());}catch(NumberFormatException e){custom.setError("Enter minutes");return;}if(minutes<1||minutes>1440){custom.setError("Use 1–1440 minutes");return;}}
   timer.edit().putBoolean(PlaybackService.FINISH,finish.isChecked()).putBoolean(PlaybackService.WAITING,false)
     .putLong(PlaybackService.DEADLINE,minutes==0?0:SystemClock.elapsedRealtime()+minutes*60000L).apply();
   render();dialog.dismiss();
  }));dialog.show();
 }
 private void startSong(int p){
  if(controller==null){message("Player connecting");return;}if(p<0||p>=visible.size())return;
  ArrayList<MediaItem> queue=new ArrayList<>();for(MusicLibrary.Track t:visible)queue.add(t.item());
  controller.setMediaItems(queue,p,0);controller.prepare();controller.play();
 }
 private void permission(){if(checkSelfPermission(MusicLibrary.permission())!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{MusicLibrary.permission()},1);else load();}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);load();}
 private void load(){
  int generation=++scanGeneration;
  Set<String> imports=new HashSet<>(getPreferences(0).getStringSet("files",Collections.emptySet()));
  count.setText("Loading library…");
  worker.execute(()->{
   MusicLibrary.Result result=new MusicLibrary(getApplicationContext()).scan(imports);
   runOnUiThread(()->{
    if(isDestroyed()||generation!=scanGeneration)return;
    playlists.remap(result.aliases);
    for(Map.Entry<String,String> alias:result.aliases.entrySet()){
     if(selected.remove(alias.getKey()))selected.add(alias.getValue());
    }
    playlists.save();
    library.clear();library.addAll(result.tracks);filter();
    if(result.scanFailed)message("Could not scan all device music");
    if(!result.missing.isEmpty())message(result.missing.size()+" unavailable imported file(s) hidden");
   });
  });
 }
 private Comparator<MusicLibrary.Track> comparator(){
  Comparator<MusicLibrary.Track> c;
  switch(sortIndex){
   case 1:c=Comparator.comparing(t->t.artist,String.CASE_INSENSITIVE_ORDER);break;
   case 2:c=Comparator.comparing(t->t.album,String.CASE_INSENSITIVE_ORDER);break;
   case 3:c=Comparator.comparingLong(t->t.duration);break;
   case 4:c=Comparator.comparingLong(t->t.added);break;
   case 5:c=Comparator.comparing(t->t.folder,String.CASE_INSENSITIVE_ORDER);break;
   default:c=Comparator.comparing(t->t.title,String.CASE_INSENSITIVE_ORDER);
  }
  c=c.thenComparing(t->t.title,String.CASE_INSENSITIVE_ORDER).thenComparing(t->t.id);
  return descending?c.reversed():c;
 }
 private void filter(){
  if(list==null||search==null)return;
  String q=search.getText().toString().toLowerCase(Locale.ROOT);
  visible.clear();visiblePlaylists.clear();
  boolean overview=showingPlaylists();
  sorts.setVisibility(overview?View.GONE:View.VISIBLE);
  importButton.setVisibility(playlistTab||addingTo!=null?View.GONE:View.VISIBLE);
  refreshButton.setVisibility(playlistTab||addingTo!=null?View.GONE:View.VISIBLE);
  playlistTools.setVisibility(playlistTab&&!overview&&!selecting?View.VISIBLE:View.GONE);
  allTab.setEnabled(playlistTab||addingTo!=null);savedTab.setEnabled(!overview);
  if(overview){
   ArrayList<String> names=new ArrayList<>();
   for(PlaylistStore.Entry e:playlists.entries)if(e.name.toLowerCase(Locale.ROOT).contains(q))visiblePlaylists.add(e);
   visiblePlaylists.sort(Comparator.comparing(e->e.name,String.CASE_INSENSITIVE_ORDER));
   for(PlaylistStore.Entry e:visiblePlaylists){int available=0;for(MusicLibrary.Track t:library)if(e.tracks.contains(t.id))available++;names.add(e.name+"\n"+available+" songs");}
   list.setChoiceMode(ListView.CHOICE_MODE_NONE);list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,names));
   count.setText(playlists.entries.isEmpty()?"No playlists yet. Create one.":visiblePlaylists.size()+" playlists · Long-press to manage");
   updateSelection();return;
  }
  int total=0;
  for(MusicLibrary.Track t:library){if(playlistTab&&!activePlaylist.tracks.contains(t.id))continue;if(addingTo!=null&&addingTo.tracks.contains(t.id))continue;total++;
   if((t.title+" "+t.artist+" "+t.album+" "+t.folder).toLowerCase(Locale.ROOT).contains(q))visible.add(t);}
  visible.sort(comparator());
  ArrayList<String> labels=new ArrayList<>();
  for(MusicLibrary.Track t:visible)labels.add(t.title+"\n"+t.artist+" · "+(t.duration>0?clock(t.duration):"—")+" · "+new File(t.folder).getName());
  list.setChoiceMode(selecting?ListView.CHOICE_MODE_MULTIPLE:ListView.CHOICE_MODE_NONE);
  list.setAdapter(new ArrayAdapter<>(this,selecting?android.R.layout.simple_list_item_multiple_choice:android.R.layout.simple_list_item_1,labels));
  list.clearChoices();
  if(selecting)for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.contains(visible.get(i).id));
  String prefix=playlistTab?activePlaylist.name+" · ":addingTo!=null?"Add to "+addingTo.name+" · ":"";
  count.setText(prefix+(total==0?(playlistTab?"Empty. Tap Add songs.":addingTo!=null?"No more songs to add.":"No music yet. Add files or refresh.") :visible.size()+" of "+total+" tracks")+(selecting?" · "+selected.size()+" selected":""));
  updateSelection();
 }
 private void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,2);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=2||result!=RESULT_OK||data==null)return;Set<String> files=new HashSet<>(getPreferences(0).getStringSet("files",Collections.emptySet()));if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)remember(data.getClipData().getItemAt(i).getUri(),files);}else if(data.getData()!=null)remember(data.getData(),files);getPreferences(0).edit().putStringSet("files",files).apply();load();}
 private void remember(Uri uri,Set<String> files){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);files.add(uri.toString());}catch(SecurityException e){message("Could not retain file access");}}
 @Override public void onStart(){super.onStart();final ListenableFuture<MediaController> pending=new MediaController.Builder(this,new SessionToken(this,new ComponentName(this,PlaybackService.class))).buildAsync();future=pending;pending.addListener(()->{if(future!=pending)return;try{controller=pending.get();controller.addListener(new Player.Listener(){@Override public void onPlayerError(androidx.media3.common.PlaybackException error){message("Playback failed: "+error.getErrorCodeName());}});render();}catch(Exception e){status.setText("Player unavailable");}},getMainExecutor());handler.post(tick);}
 @Override public void onStop(){handler.removeCallbacks(tick);if(future!=null)MediaController.releaseFuture(future);future=null;controller=null;super.onStop();}
 @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
