package io.github.muritane.tonwiese;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
 private TextView playerState, status, info, time, count;
 private String currentTrackId;
 private PlaybackState playbackState;
 private Map<String,String> trackAliases=Collections.emptyMap();
 private boolean libraryLoaded;
 private ListView list;
 private SeekBar seek;
 private Button play, shuffle, repeat, sleep, allTab, savedTab, edit, apply, order;
 private EditText search;
 private SharedPreferences timer;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final Runnable tick=new Runnable(){public void run(){render();handler.postDelayed(this,500);}};
 private static final int BACKGROUND=0xff0f1714, PANEL=0xff192820, CONTROL=0xff293a30,
     LINE=0xff344a3c, INK=0xfff0f7f1, MUTED=0xffb5c8bb, ACCENT=0xffc7f285, DARK=0xff172211;
 private static final String[] SORT={"Name","Artist","Album","Duration","Date added / modified","Folder"};
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(INK);return t;}
 private GradientDrawable shape(int color,int radius,int border){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(border!=0)g.setStroke(dp(1),border);return g;}
 private void styleButton(Button b,boolean primary,boolean activeTab){
  int fill=primary?ACCENT:activeTab?LINE:CONTROL;
  b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x33000000:0x33ffffff),
      shape(fill,primary?22:14,0),null));
  b.setTextColor(primary?DARK:activeTab?ACCENT:INK);
 }
 private Button button(LinearLayout row,String label,Runnable action){
  Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(13);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
  b.setPadding(dp(6),dp(4),dp(6),dp(4));styleButton(b,false,false);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,lp);
  b.setOnClickListener(v->action.run());return b;
 }
 private void singleLineLabel(TextView view){view.setMaxLines(1);view.setEllipsize(TextUtils.TruncateAt.END);}
 private LinearLayout row(LinearLayout root){LinearLayout r=new LinearLayout(this);root.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  timer=getSharedPreferences(PlaybackService.TIMER,MODE_PRIVATE);
  playlists=new PlaylistStore(getPreferences(0));
  playbackState=new PlaybackState(this);
  playlistTab=getPreferences(0).getBoolean("playlist_tab",false);
  String playlistId=getPreferences(0).getString("active_playlist",null);
  if(playlistTab&&playlistId!=null)for(PlaylistStore.Entry e:playlists.entries)if(e.id.equals(playlistId)){activePlaylist=e;break;}
  sortIndex=Math.max(0,Math.min(SORT.length-1,getPreferences(0).getInt("sort",0)));
  descending=getPreferences(0).getBoolean("descending",false);
  boolean split=getResources().getConfiguration().screenWidthDp>=560;
  LinearLayout screen=new LinearLayout(this);screen.setOrientation(split?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
  screen.setBackgroundColor(BACKGROUND);screen.setPadding(dp(14),dp(8),dp(14),dp(8));
  screen.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft()+dp(14),i.getSystemWindowInsetTop()+dp(8),
       i.getSystemWindowInsetRight()+dp(14),i.getSystemWindowInsetBottom()+dp(8));return i;
  });
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
  screen.addView(root,split?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
  TextView wordmark=text("Tonwiese",27);wordmark.setTypeface(null,Typeface.BOLD);if(Build.VERSION.SDK_INT>=28)wordmark.setAccessibilityHeading(true);root.addView(wordmark);
  LinearLayout tabs=row(root);
  allTab=button(tabs,"All songs",()->switchTab(false));
  savedTab=button(tabs,"Playlists",()->switchTab(true));
  search=new EditText(this);search.setSingleLine(true);search.setHint("Search your music");search.setTextSize(15);
  search.setTextColor(INK);search.setHintTextColor(MUTED);search.setMinHeight(dp(48));
  search.setBackground(shape(PANEL,14,LINE));search.setPadding(dp(12),dp(4),dp(12),dp(4));
  LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,-2);searchParams.setMargins(0,dp(4),0,dp(4));root.addView(search,searchParams);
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
  count=text("Loading library…",13);count.setTextColor(MUTED);count.setPadding(dp(4),dp(4),0,dp(4));root.addView(count);
  list=new ListView(this);list.setDivider(new ColorDrawable(LINE));list.setDividerHeight(dp(1));root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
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
  LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(11),dp(9),dp(11),dp(8));
  card.setBackground(shape(PANEL,21,LINE));
  LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(split?dp(260):-1,-2);
  if(split){cardParams.gravity=Gravity.CENTER_VERTICAL;cardParams.setMarginStart(dp(10));}
  else cardParams.topMargin=dp(6);
  screen.addView(card,cardParams);
  LinearLayout identity=row(card);identity.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout.LayoutParams artParams=new LinearLayout.LayoutParams(dp(54),dp(54));artParams.setMarginEnd(dp(11));
  identity.addView(new RecordArt(),artParams);
  LinearLayout metadata=new LinearLayout(this);metadata.setOrientation(LinearLayout.VERTICAL);
  identity.addView(metadata,new LinearLayout.LayoutParams(0,-2,1));
  playerState=text("PLAYER",11);playerState.setTypeface(null,Typeface.BOLD);playerState.setLetterSpacing(0.13f);
  playerState.setTextColor(ACCENT);metadata.addView(playerState);
  status=text("Nothing playing",21);status.setTypeface(null,Typeface.BOLD);if(Build.VERSION.SDK_INT>=28)status.setAccessibilityHeading(true);
  singleLineLabel(status);metadata.addView(status);
  info=text("Choose a song",13);info.setTextColor(MUTED);singleLineLabel(info);metadata.addView(info);
  seek=new SeekBar(this);seek.setMax(1000);seek.setEnabled(false);seek.setContentDescription("Playback position");
  seek.setProgressTintList(ColorStateList.valueOf(ACCENT));seek.setThumbTintList(ColorStateList.valueOf(ACCENT));card.addView(seek);
  time=text("0:00 / 0:00",12);time.setTextColor(MUTED);time.setGravity(Gravity.CENTER);card.addView(time);
  seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&controller!=null&&controller.getDuration()>0)time.setText(clock(controller.getDuration()*p/1000)+" / "+clock(controller.getDuration()));}
   public void onStartTrackingTouch(SeekBar s){dragging=true;} public void onStopTrackingTouch(SeekBar s){if(controller!=null&&controller.getDuration()>0)controller.seekTo(controller.getDuration()*s.getProgress()/1000);dragging=false;}
  });
  LinearLayout controls=row(card);
  button(controls,"Previous",()->{if(controller!=null)controller.seekToPrevious();});
  play=button(controls,"Play",this::togglePlayback);styleButton(play,true,false);
  button(controls,"Next",()->{if(controller!=null)controller.seekToNextMediaItem();});
  LinearLayout modes=row(card);
  shuffle=button(modes,"Shuffle off",()->{if(controller!=null)controller.setShuffleModeEnabled(!controller.getShuffleModeEnabled());});
  repeat=button(modes,"Repeat off",this::cycleRepeat);
  sleep=button(modes,"Sleep off",this::sleepDialog);
  setContentView(screen);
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
 private void saveLibraryView(){
  SharedPreferences.Editor edit=getPreferences(0).edit().putBoolean("playlist_tab",playlistTab);
  if(activePlaylist!=null)edit.putString("active_playlist",activePlaylist.id);else edit.remove("active_playlist");
  edit.apply();
 }
 private void switchTab(boolean saved){playlistTab=saved;activePlaylist=null;addingTo=null;selecting=false;selected.clear();saveLibraryView();search.setText("");filter();}
 private void openPlaylist(PlaylistStore.Entry entry){playlistTab=true;activePlaylist=entry;addingTo=null;selecting=false;selected.clear();saveLibraryView();search.setText("");filter();}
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
 private void updateText(TextView view,CharSequence value){if(!TextUtils.equals(view.getText(),value))view.setText(value);}
 private void render(){
  long deadline=timer.getLong(PlaybackService.DEADLINE,0);
  updateText(sleep,timer.getBoolean(PlaybackService.WAITING,false)?"Finish song":deadline>0?"Sleep "+clock(deadline-SystemClock.elapsedRealtime()):"Sleep off");
  if(controller==null)return;
  MediaItem item=controller.getCurrentMediaItem();
  String id=item==null?null:trackAliases.getOrDefault(item.mediaId,item.mediaId);
  if(!Objects.equals(id,currentTrackId)){currentTrackId=id;list.invalidateViews();}
  updateText(status,item==null?"Nothing playing":item.mediaMetadata.title==null?"Unknown title":item.mediaMetadata.title);
  updateText(info,item==null?"Choose a song":item.mediaMetadata.artist==null?"Unknown artist":item.mediaMetadata.artist);
  boolean canPause=controller.getPlayWhenReady()&&controller.getPlaybackState()!=Player.STATE_ENDED;
  updateText(playerState,item==null?"PLAYER":controller.isPlaying()?"NOW PLAYING":
      controller.getPlaybackState()==Player.STATE_ENDED?"FINISHED":canPause&&controller.getPlaybackState()==Player.STATE_BUFFERING?"LOADING":"PAUSED");
  updateText(play,canPause?"Pause":"Play");
  updateText(shuffle,controller.getShuffleModeEnabled()?"Shuffle on":"Shuffle off");
  int mode=controller.getRepeatMode();updateText(repeat,mode==Player.REPEAT_MODE_ONE?"Repeat one":mode==Player.REPEAT_MODE_ALL?"Repeat all":"Repeat off");
  long d=controller.getDuration(),pos=controller.getCurrentPosition();seek.setEnabled(d>0);
  if(!dragging){seek.setProgress(d>0?(int)Math.min(1000,Math.max(0,1000*pos/d)):0);updateText(time,clock(pos)+" / "+clock(d));}
 }
 private void cycleRepeat(){
  if(controller==null)return;
  switch(controller.getRepeatMode()){
   case Player.REPEAT_MODE_ONE:controller.setRepeatMode(Player.REPEAT_MODE_ALL);break;
   case Player.REPEAT_MODE_ALL:controller.setRepeatMode(Player.REPEAT_MODE_OFF);break;
   default:controller.setRepeatMode(Player.REPEAT_MODE_ONE);
  }
 }
 private void togglePlayback(){
  if(controller==null){message("Player connecting");return;}
  if(controller.getPlaybackState()==Player.STATE_ENDED&&controller.getMediaItemCount()>0){
   controller.seekToDefaultPosition(controller.getCurrentMediaItemIndex());controller.play();
  }else if(controller.getPlayWhenReady())controller.pause();
  else if(controller.getMediaItemCount()>0){
   if(controller.getPlaybackState()==Player.STATE_IDLE)controller.prepare();
   controller.play();
  }else if(!visible.isEmpty()&&!selecting)startSong(0);
  else message(libraryLoaded?"Choose a song first":"Loading library");
 }
 private void sleepDialog(){
  if(controller==null){message("Player connecting");return;}
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(8),dp(20),dp(8));
  RadioGroup options=new RadioGroup(this);String[] choices={"Off","10 minutes","15 minutes","30 minutes","Custom minutes"};
  int[] choiceIds={R.id.sleep_off,R.id.sleep_ten,R.id.sleep_fifteen,R.id.sleep_thirty,R.id.sleep_custom};
  int checked=Math.max(0,Math.min(choiceIds.length-1,timer.getInt(PlaybackService.TIMER_PRESET,0)));
  for(int i=0;i<choices.length;i++){
   RadioButton b=new RadioButton(this);b.setId(choiceIds[i]);b.setText(choices[i]);options.addView(b);
  }
  options.check(choiceIds[checked]);box.addView(options);
  EditText custom=new EditText(this);custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
  custom.setHint("Custom: 1–1440 minutes");custom.setText(Integer.toString(timer.getInt(PlaybackService.TIMER_CUSTOM,20)));
  box.addView(custom);
  CheckBox finish=new CheckBox(this);finish.setText("Play until current song ends");finish.setChecked(timer.getBoolean(PlaybackService.FINISH,false));box.addView(finish);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Sleep timer").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();
  dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
   int choice=0;
   for(int i=0;i<choiceIds.length;i++)if(choiceIds[i]==options.getCheckedRadioButtonId()){choice=i;break;}
   int minutes=choice==1?10:choice==2?15:choice==3?30:0;
   if(choice==4){try{minutes=Integer.parseInt(custom.getText().toString());}catch(NumberFormatException e){custom.setError("Enter minutes");return;}if(minutes<1||minutes>1440){custom.setError("Use 1–1440 minutes");return;}}
   SharedPreferences.Editor edit=timer.edit().putBoolean(PlaybackService.FINISH,finish.isChecked())
       .putBoolean(PlaybackService.WAITING,false).putInt(PlaybackService.TIMER_PRESET,choice)
       .putLong(PlaybackService.DEADLINE,minutes==0?0:SystemClock.elapsedRealtime()+minutes*60000L);
   if(choice==4)edit.putInt(PlaybackService.TIMER_CUSTOM,minutes);
   edit.apply();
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
    library.clear();library.addAll(result.tracks);trackAliases=result.aliases;libraryLoaded=true;
    restorePlayback();filter();render();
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
  boolean allActive=!playlistTab;
  styleButton(allTab,false,allActive);styleButton(savedTab,false,!allActive);
  allTab.setSelected(allActive);savedTab.setSelected(!allActive);
  allTab.setEnabled(!allActive||addingTo!=null);savedTab.setEnabled(!overview);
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
  list.setChoiceMode(selecting?ListView.CHOICE_MODE_MULTIPLE:ListView.CHOICE_MODE_NONE);
  list.setAdapter(new SongAdapter(selecting));
  list.clearChoices();
  if(selecting)for(int i=0;i<visible.size();i++)list.setItemChecked(i,selected.contains(visible.get(i).id));
  String prefix=playlistTab?activePlaylist.name+" · ":addingTo!=null?"Add to "+addingTo.name+" · ":"";
  count.setText(prefix+(total==0?(playlistTab?"Empty. Tap Add songs.":addingTo!=null?"No more songs to add.":"No music yet. Add files or refresh.") :visible.size()+" of "+total+" tracks")+(selecting?" · "+selected.size()+" selected":""));
  updateSelection();
 }
 private void pick(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,2);}
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=2||result!=RESULT_OK||data==null)return;Set<String> files=new HashSet<>(getPreferences(0).getStringSet("files",Collections.emptySet()));if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)remember(data.getClipData().getItemAt(i).getUri(),files);}else if(data.getData()!=null)remember(data.getData(),files);getPreferences(0).edit().putStringSet("files",files).apply();load();}
 private void remember(Uri uri,Set<String> files){try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);files.add(uri.toString());}catch(SecurityException e){message("Could not retain file access");}}
 private void clearPlayer(String title){
  if(currentTrackId!=null){currentTrackId=null;list.invalidateViews();}
  updateText(playerState,"PLAYER");updateText(status,title);updateText(info,"Choose a song");
  updateText(play,"Play");seek.setEnabled(false);seek.setProgress(0);updateText(time,"0:00 / 0:00");
 }
 private void restorePlayback(){
  if(libraryLoaded&&controller!=null)playbackState.restoreQueue(controller,library,trackAliases);
 }
 @Override public void onStart(){
  super.onStart();
  final ListenableFuture<MediaController> pending=new MediaController.Builder(this,
      new SessionToken(this,new ComponentName(this,PlaybackService.class)))
      .setListener(new MediaController.Listener(){
       @Override public void onDisconnected(MediaController disconnected){
        if(controller==disconnected){controller=null;clearPlayer("Player unavailable");}
       }
      }).buildAsync();
  future=pending;
  pending.addListener(()->{
   if(future!=pending)return;
   try{
    controller=pending.get();
    controller.addListener(new Player.Listener(){
     @Override public void onEvents(Player player,Player.Events events){render();}
     @Override public void onPlayerError(androidx.media3.common.PlaybackException error){message("Playback failed: "+error.getErrorCodeName());}
    });
    restorePlayback();render();
   }catch(Exception e){controller=null;clearPlayer("Player unavailable");}
  },handler::post);
  handler.post(tick);
 }
 private final class SongAdapter extends ArrayAdapter<MusicLibrary.Track> {
  private final boolean withChecks;
  SongAdapter(boolean withChecks){
   super(MainActivity.this,withChecks?android.R.layout.simple_list_item_multiple_choice:android.R.layout.simple_list_item_1,new ArrayList<>(visible));
   this.withChecks=withChecks;
  }
  @Override public View getView(int position,View convertView,ViewGroup parent){
   TextView row=(TextView)super.getView(position,convertView,parent);
   MusicLibrary.Track track=getItem(position);
   if(track==null)return row;
   boolean current=track.id.equals(currentTrackId);
   row.setText((current?"Current track · ":"")+track.title+"\n"+track.artist+" · "+
       (track.duration>0?clock(track.duration):"—")+" · "+new File(track.folder).getName());
   row.setTextColor(current?ACCENT:INK);
   row.setBackground(current?shape(CONTROL,10,LINE):null);
   row.setTextSize(14);
   row.setTypeface(null,current?Typeface.BOLD:Typeface.NORMAL);
   if(!withChecks){row.setPadding(dp(12),dp(7),dp(12),dp(7));row.setMinHeight(dp(54));}
   return row;
  }
 }
 /** Static record illustration made from native shapes; no image files or animation. */
 private final class RecordArt extends View {
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  RecordArt(){super(MainActivity.this);setBackground(shape(CONTROL,14,LINE));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  @Override protected void onDraw(Canvas c){
   super.onDraw(c);
   float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*0.72f;
   paint.setStyle(Paint.Style.FILL);paint.setColor(DARK);c.drawCircle(x,y,r,paint);
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(MUTED);
   c.drawCircle(x,y,r*0.88f,paint);c.drawCircle(x,y,r*0.69f,paint);
   paint.setStyle(Paint.Style.FILL);paint.setColor(ACCENT);c.drawCircle(x,y,r*0.38f,paint);
   paint.setColor(DARK);c.drawCircle(x,y,dp(2),paint);
  }
 }
 @Override public void onStop(){
  handler.removeCallbacks(tick);
  ListenableFuture<MediaController> pending=future;future=null;controller=null;dragging=false;
  if(pending!=null)MediaController.releaseFuture(pending);
  clearPlayer("Nothing playing");super.onStop();
 }
 @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
